from __future__ import annotations

import asyncio
import json
import logging
from contextlib import asynccontextmanager
from typing import Any, AsyncIterator

from fastapi import Depends, FastAPI, HTTPException
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles
from sqlalchemy.ext.asyncio import AsyncSession

from .app_paths import get_resource_path
from .auth import get_current_admin, get_current_user
from .config import APP_PORT, DEVICE_NAME, DISK_SCAN_INTERVAL_SECONDS, WEB_DIST_DIR
from .database import AsyncSessionLocal, close_db, get_session, init_db
from .disk_manager import DiskManagerError
from .mdns import MDNSServiceAdvertiser
from .models import StorageDisk, User
from .routers import admin, auth, faces, license, media, rules, system, upload
from .schemas import DiskCandidateResponse, DiskRegisterRequest, DiskResponse
from .services import admin_job_service, disk_manager, face_scan_service


logger = logging.getLogger(__name__)
WEB_INDEX_HEADERS = {
    "Cache-Control": "no-cache, no-store, must-revalidate",
    "Pragma": "no-cache",
    "Expires": "0",
}


def _load_app_version() -> str:
    version_file = get_resource_path("version.json")
    try:
        payload = json.loads(version_file.read_text(encoding="utf-8"))
        version = payload["version"]
    except (OSError, KeyError, TypeError, json.JSONDecodeError) as exc:
        raise RuntimeError(f"Unable to read application version from {version_file}") from exc
    if not isinstance(version, str) or not version:
        raise RuntimeError(f"Invalid application version in {version_file}")
    return version


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    await init_db()
    await admin_job_service.fail_interrupted_jobs()
    async with AsyncSessionLocal() as session:
        try:
            await disk_manager.refresh_disks(session)
        except Exception:
            logger.exception("Initial external disk scan failed")

    advertiser = MDNSServiceAdvertiser(DEVICE_NAME, APP_PORT)
    try:
        await asyncio.to_thread(advertiser.start)
    except Exception:
        logger.exception("mDNS advertisement failed")

    scan_task = asyncio.create_task(_disk_scan_loop(), name="disk-scan")
    app.state.mdns_advertiser = advertiser
    try:
        yield
    finally:
        scan_task.cancel()
        await asyncio.gather(scan_task, return_exceptions=True)
        await admin_job_service.shutdown()
        await face_scan_service.shutdown()
        await asyncio.to_thread(advertiser.stop)
        await close_db()


app = FastAPI(
    title="LanPhotoNAS",
    version=_load_app_version(),
    lifespan=lifespan,
)
app.include_router(upload.router)
app.include_router(media.router)
app.include_router(admin.router)
app.include_router(rules.router)
app.include_router(auth.router)
app.include_router(license.router)
app.include_router(system.router)
app.include_router(faces.router)

if (WEB_DIST_DIR / "assets").is_dir():
    app.mount(
        "/assets",
        StaticFiles(directory=WEB_DIST_DIR / "assets"),
        name="web-assets",
    )


@app.get("/")
async def root() -> Any:
    index_path = WEB_DIST_DIR / "index.html"
    if index_path.is_file():
        return FileResponse(index_path, headers=WEB_INDEX_HEADERS)
    return {
        "service": "LanPhotoNAS",
        "docs": "/docs",
        "health": "/api/health",
    }


@app.get("/api/health")
async def health() -> dict[str, str]:
    return {"status": "ok"}


@app.get("/api/ping")
async def ping() -> dict[str, str]:
    """Unauthenticated LAN heartbeat used by the Android connection manager."""
    return {"status": "pong"}


@app.get("/api/disks", response_model=list[DiskResponse])
async def list_disks(
    session: AsyncSession = Depends(get_session),
    _user: User = Depends(get_current_user),
) -> list[StorageDisk]:
    try:
        return await disk_manager.refresh_disks(session)
    except Exception as exc:
        raise HTTPException(
            status_code=500, detail="failed_to_scan_disks"
        ) from exc


@app.get("/api/disks/candidates", response_model=list[DiskCandidateResponse])
async def list_disk_candidates(
    _admin: User = Depends(get_current_admin),
) -> list[dict[str, Any]]:
    volumes = await asyncio.to_thread(disk_manager.scan_volumes)
    return [
        {
            "volume_name": volume.volume_name,
            "mount_path": str(volume.mount_path),
            "metadata": (
                volume.metadata.to_dict() if volume.metadata is not None else None
            ),
        }
        for volume in volumes
    ]


@app.post("/api/disks/register", response_model=DiskResponse)
async def register_disk(
    payload: DiskRegisterRequest,
    session: AsyncSession = Depends(get_session),
    _admin: User = Depends(get_current_admin),
) -> StorageDisk:
    try:
        return await disk_manager.register_disk(
            session,
            mount_path=payload.mount_path,
            disk_name=payload.disk_name,
        )
    except DiskManagerError as exc:
        raise HTTPException(
            status_code=exc.status_code, detail=exc.message
        ) from exc


async def _disk_scan_loop() -> None:
    while True:
        await asyncio.sleep(DISK_SCAN_INTERVAL_SECONDS)
        try:
            async with AsyncSessionLocal() as session:
                await disk_manager.refresh_disks(session)
        except asyncio.CancelledError:
            raise
        except Exception:
            logger.exception("Periodic external disk scan failed")


@app.get("/{full_path:path}", include_in_schema=False)
async def serve_web_app(full_path: str) -> FileResponse:
    if full_path.startswith("api/"):
        raise HTTPException(status_code=404, detail="api_route_not_found")
    index_path = WEB_DIST_DIR / "index.html"
    if not index_path.is_file():
        raise HTTPException(status_code=404, detail="web_build_not_found")

    candidate = (WEB_DIST_DIR / full_path).resolve()
    web_root = WEB_DIST_DIR.resolve()
    try:
        candidate.relative_to(web_root)
    except ValueError as exc:
        raise HTTPException(status_code=404, detail="not_found") from exc
    if candidate.is_file() and candidate != index_path.resolve():
        return FileResponse(candidate)
    return FileResponse(index_path, headers=WEB_INDEX_HEADERS)


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        "backend.main:app",
        host="0.0.0.0",
        port=APP_PORT,
        reload=False,
    )

