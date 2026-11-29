from __future__ import annotations

import asyncio
import math
import mimetypes
import os
from datetime import datetime, timedelta
from pathlib import Path
from typing import Annotated, Any, AsyncIterator, Literal, Optional

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from fastapi.responses import FileResponse, JSONResponse, StreamingResponse
from sqlalchemy import case, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from ..auth import get_current_user
from ..config import PICTURES_DIR, THUMBNAILS_DIR
from ..database import get_session
from ..models import MediaItem, StorageDisk, User
from ..schemas import (
    CheckHashesRequest,
    CheckHashesResponse,
    MediaItemResponse,
    MediaFolderResponse,
    MediaListResponse,
    MediaStatsResponse,
    TimelineResponse,
)


router = APIRouter(prefix="/api/media", tags=["media"])


@router.post("/check_hashes", response_model=CheckHashesResponse)
async def check_hashes(
    payload: CheckHashesRequest,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
    user_id: Annotated[Optional[int], Query(gt=0)] = None,
) -> CheckHashesResponse:
    owner_id = _single_owner_id(current_user, user_id)
    hashes = [value.lower() for value in payload.hashes]
    completed = (
        await session.scalars(
            select(MediaItem.file_hash).where(
                MediaItem.user_id == owner_id,
                MediaItem.file_hash.in_(hashes),
            )
        )
    ).all()
    return CheckHashesResponse(completed_hashes=sorted(set(completed)))


@router.get("/timeline", response_model=TimelineResponse)
async def media_timeline(
    page: Annotated[int, Query(ge=1)] = 1,
    page_size: Annotated[int, Query(ge=1, le=200)] = 50,
    year: Annotated[Optional[int], Query(ge=1900, le=2100)] = None,
    month: Annotated[Optional[int], Query(ge=1, le=12)] = None,
    day: Annotated[Optional[int], Query(ge=1, le=31)] = None,
    storage_type: Annotated[
        Literal["all", "mac_local", "external_disk"], Query()
    ] = "all",
    media_type: Annotated[
        Optional[Literal["image", "video"]], Query()
    ] = None,
    folder_name: Annotated[Optional[str], Query(max_length=255)] = None,
    user_id: Annotated[Optional[int], Query(gt=0)] = None,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> TimelineResponse:
    normalized_folder_name = folder_name.strip() if folder_name else None
    if not normalized_folder_name:
        normalized_folder_name = None
    start, end = _time_bounds(year=year, month=month, day=day)
    query = select(MediaItem)
    count_query = select(func.count()).select_from(MediaItem)
    conditions = _owner_conditions(current_user, user_id)
    if start is not None and end is not None:
        conditions.extend(
            [MediaItem.taken_at >= start, MediaItem.taken_at < end]
        )
    if storage_type != "all":
        conditions.append(MediaItem.storage_type == storage_type)
    if media_type is not None:
        conditions.append(MediaItem.media_type == media_type)
    if normalized_folder_name is not None:
        conditions.append(MediaItem.folder_name == normalized_folder_name)
    if conditions:
        query = query.where(*conditions)
        count_query = count_query.where(*conditions)

    total = int((await session.scalar(count_query)) or 0)
    items = (
        await session.scalars(
            query.order_by(
                MediaItem.taken_at.desc(),
                MediaItem.id.desc(),
            )
            .limit(page_size)
            .offset((page - 1) * page_size)
        )
    ).all()
    disks = await _load_disks(session)
    users = await _load_users(session)
    return TimelineResponse(
        items=[_media_response(item, disks, users) for item in items],
        total=total,
        page=page,
        page_size=page_size,
        total_pages=math.ceil(total / page_size) if total else 0,
        year=year,
        month=month,
        day=day,
        storage_type=storage_type,
        folder_name=normalized_folder_name,
    )


@router.get("/folders", response_model=list[MediaFolderResponse])
async def list_media_folders(
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
    user_id: Annotated[Optional[int], Query(gt=0)] = None,
) -> list[MediaFolderResponse]:
    owner_conditions = _owner_conditions(current_user, user_id)
    rows = (
        await session.execute(
            select(
                MediaItem.user_id,
                MediaItem.folder_name,
                func.count(MediaItem.id),
                func.coalesce(func.sum(MediaItem.file_size), 0),
                func.sum(case((MediaItem.storage_type == "mac_local", 1), else_=0)),
                func.sum(
                    case((MediaItem.storage_type == "external_disk", 1), else_=0)
                ),
            )
            .where(*owner_conditions)
            .group_by(MediaItem.user_id, MediaItem.folder_name)
            .order_by(MediaItem.folder_name.desc(), MediaItem.user_id)
        )
    ).all()
    users = await _load_users(session)
    folders: list[MediaFolderResponse] = []
    for owner_id, folder_name, count, total_size, mac_count, external_count in rows:
        owner = users.get(owner_id)
        if not folder_name or owner is None:
            continue
        cover = await session.scalar(
            select(MediaItem)
            .where(
                MediaItem.user_id == owner_id,
                MediaItem.folder_name == folder_name,
            )
            .order_by(MediaItem.taken_at.desc(), MediaItem.id.desc())
            .limit(1)
        )
        if cover is None:
            continue
        mac_count = int(mac_count or 0)
        external_count = int(external_count or 0)
        storage_location = (
            "mixed"
            if mac_count and external_count
            else "external_disk"
            if external_count
            else "mac_local"
        )
        folders.append(
            MediaFolderResponse(
                user_id=owner_id,
                username=owner.username,
                display_name=owner.display_name,
                folder_name=folder_name,
                cover_media_id=cover.id,
                cover_thumb_url=f"/api/media/thumbnail/{cover.id}",
                cover_media_type=cover.media_type,
                media_count=int(count),
                total_size=int(total_size or 0),
                storage_location=storage_location,
                mac_local_count=mac_count,
                external_disk_count=external_count,
            )
        )
    return folders


@router.get("/stats", response_model=MediaStatsResponse)
async def media_stats(
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
    user_id: Annotated[Optional[int], Query(gt=0)] = None,
) -> MediaStatsResponse:
    owner_conditions = _owner_conditions(current_user, user_id)
    row = (
        await session.execute(
            select(
                func.count(MediaItem.id),
                func.coalesce(
                    func.sum(case((MediaItem.media_type == "image", 1), else_=0)),
                    0,
                ),
                func.coalesce(
                    func.sum(case((MediaItem.media_type == "video", 1), else_=0)),
                    0,
                ),
                func.coalesce(
                    func.sum(
                        case(
                            (MediaItem.storage_type == "mac_local", 1),
                            else_=0,
                        )
                    ),
                    0,
                ),
                func.coalesce(
                    func.sum(
                        case(
                            (MediaItem.storage_type == "external_disk", 1),
                            else_=0,
                        )
                    ),
                    0,
                ),
                func.coalesce(
                    func.sum(
                        case(
                            (
                                MediaItem.storage_type == "mac_local",
                                MediaItem.file_size,
                            ),
                            else_=0,
                        )
                    ),
                    0,
                ),
                func.coalesce(
                    func.sum(
                        case(
                            (
                                MediaItem.storage_type == "external_disk",
                                MediaItem.file_size,
                            ),
                            else_=0,
                        )
                    ),
                    0,
                ),
            )
            .where(*owner_conditions)
        )
    ).one()
    return MediaStatsResponse(
        total_items=int(row[0] or 0),
        total_images=int(row[1] or 0),
        total_videos=int(row[2] or 0),
        mac_local_count=int(row[3] or 0),
        external_disk_count=int(row[4] or 0),
        mac_local_bytes=int(row[5] or 0),
        external_disk_bytes=int(row[6] or 0),
    )


@router.get("", response_model=MediaListResponse)
async def list_media(
    limit: Annotated[int, Query(ge=1, le=200)] = 50,
    offset: Annotated[int, Query(ge=0)] = 0,
    media_type: Annotated[
        Optional[Literal["image", "video"]], Query()
    ] = None,
    user_id: Annotated[Optional[int], Query(gt=0)] = None,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> MediaListResponse:
    conditions = _owner_conditions(current_user, user_id)
    query = select(MediaItem).where(*conditions)
    count_query = select(func.count()).select_from(MediaItem).where(*conditions)
    if media_type is not None:
        query = query.where(MediaItem.media_type == media_type)
        count_query = count_query.where(MediaItem.media_type == media_type)
    total = int((await session.scalar(count_query)) or 0)
    items = (
        await session.scalars(
            query.order_by(
                MediaItem.taken_at.desc(),
                MediaItem.id.desc(),
            )
            .limit(limit)
            .offset(offset)
        )
    ).all()
    disks = await _load_disks(session)
    users = await _load_users(session)
    return MediaListResponse(
        items=[_media_response(item, disks, users) for item in items],
        total=total,
        limit=limit,
        offset=offset,
    )


@router.get("/thumbnail/{media_id}")
async def get_thumbnail(
    media_id: int,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> FileResponse:
    media = await session.get(MediaItem, media_id)
    if media is None or not _can_access_media(current_user, media):
        raise HTTPException(status_code=404, detail="media_not_found")
    path = _safe_join(THUMBNAILS_DIR, media.thumb_path)
    if not path.is_file():
        raise HTTPException(status_code=404, detail="thumbnail_not_found")
    return FileResponse(
        path,
        media_type="image/webp",
        headers={"Cache-Control": "private, max-age=31536000, immutable"},
    )


@router.get("/raw/{media_id}")
async def get_raw_media(
    media_id: int,
    request: Request,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> Any:
    media = await session.get(MediaItem, media_id)
    if media is None or not _can_access_media(current_user, media):
        raise HTTPException(status_code=404, detail="media_not_found")

    source_root = PICTURES_DIR
    if media.storage_type == "external_disk":
        disk = (
            await session.get(StorageDisk, media.disk_uuid)
            if media.disk_uuid
            else None
        )
        if disk is None or not disk.is_online or not disk.mount_path:
            return JSONResponse(
                status_code=428,
                content={
                    "error": "disk_offline",
                    "disk_name": disk.disk_name if disk else "未知硬盘",
                },
            )
        source_root = Path(disk.mount_path)

    path = _safe_join(source_root, media.relative_path)
    if not path.is_file():
        raise HTTPException(status_code=404, detail="media_file_not_found")

    content_type = (
        mimetypes.guess_type(media.file_name)[0] or "application/octet-stream"
    )
    common_headers = {
        "Accept-Ranges": "bytes",
        "ETag": f'"{media.file_hash}"',
    }
    range_header = request.headers.get("range")
    if range_header is None:
        return FileResponse(
            path,
            media_type=content_type,
            headers=common_headers,
        )

    file_size = path.stat().st_size
    try:
        start, end = _parse_byte_range(range_header, file_size)
    except ValueError:
        return JSONResponse(
            status_code=416,
            content={"error": "range_not_satisfiable"},
            headers={
                **common_headers,
                "Content-Range": f"bytes */{file_size}",
            },
        )

    length = end - start + 1
    return StreamingResponse(
        _stream_file_range(path, start, length, request),
        status_code=206,
        media_type=content_type,
        headers={
            **common_headers,
            "Content-Range": f"bytes {start}-{end}/{file_size}",
            "Content-Length": str(length),
        },
    )


async def _load_disks(session: AsyncSession) -> dict[str, StorageDisk]:
    disks = (await session.scalars(select(StorageDisk))).all()
    return {disk.disk_uuid: disk for disk in disks}


async def _load_users(session: AsyncSession) -> dict[int, User]:
    users = (await session.scalars(select(User))).all()
    return {user.id: user for user in users}


def _owner_conditions(
    current_user: User,
    requested_user_id: int | None,
) -> list[Any]:
    if not current_user.is_admin:
        return [MediaItem.user_id == current_user.id]
    if requested_user_id is not None:
        return [MediaItem.user_id == requested_user_id]
    # Admin "all members" view intentionally has no owner predicate.
    return []


def _single_owner_id(current_user: User, requested_user_id: int | None) -> int:
    if current_user.is_admin and requested_user_id is not None:
        return requested_user_id
    return current_user.id


def _can_access_media(current_user: User, media: MediaItem) -> bool:
    return current_user.is_admin or media.user_id == current_user.id


def _media_response(
    media: MediaItem,
    disks: dict[str, StorageDisk],
    users: dict[int, User],
) -> MediaItemResponse:
    owner = users.get(media.user_id)
    if owner is None:
        raise HTTPException(status_code=500, detail="media_owner_not_found")
    disk = disks.get(media.disk_uuid) if media.disk_uuid else None
    is_online = (
        True
        if media.storage_type == "mac_local"
        else bool(disk and disk.is_online)
    )
    available_root = (
        Path(disk.mount_path)
        if disk and disk.mount_path
        else PICTURES_DIR
    )
    try:
        is_available = is_online and _safe_join(
            available_root, media.relative_path
        ).is_file()
    except (OSError, ValueError, HTTPException):
        is_available = False
    return MediaItemResponse(
        id=media.id,
        user_id=media.user_id,
        username=owner.username,
        display_name=owner.display_name,
        file_hash=media.file_hash,
        file_name=media.file_name,
        media_type=media.media_type,
        taken_at=media.taken_at,
        width=media.width,
        height=media.height,
        duration=media.duration,
        storage_type=media.storage_type,
        disk_uuid=media.disk_uuid,
        relative_path=media.relative_path,
        folder_name=media.folder_name,
        thumb_path=media.thumb_path,
        file_size=media.file_size,
        created_at=media.created_at,
        thumb_url=f"/api/media/thumbnail/{media.id}",
        raw_url=f"/api/media/raw/{media.id}",
        disk_name=disk.disk_name if disk else None,
        is_online=is_online,
        is_available=is_available,
    )


def _time_bounds(
    *,
    year: Optional[int],
    month: Optional[int],
    day: Optional[int],
) -> tuple[Optional[datetime], Optional[datetime]]:
    if month is not None and year is None:
        raise HTTPException(status_code=422, detail="month requires year")
    if day is not None and (year is None or month is None):
        raise HTTPException(
            status_code=422, detail="day requires year and month"
        )
    if year is None:
        return None, None
    if month is None:
        return datetime(year, 1, 1), datetime(year + 1, 1, 1)
    start = datetime(year, month, day or 1)
    if day is not None:
        end = start + timedelta(days=1)
    elif month == 12:
        end = datetime(year + 1, 1, 1)
    else:
        end = datetime(year, month + 1, 1)
    return start, end


def _safe_join(root: Path, relative_path: str) -> Path:
    relative = Path(relative_path)
    if relative.is_absolute() or ".." in relative.parts:
        raise HTTPException(status_code=500, detail="invalid_stored_path")
    root_absolute = root.absolute()
    candidate = Path(os.path.normpath(root_absolute / relative))
    try:
        candidate.relative_to(root_absolute)
    except ValueError as exc:
        raise HTTPException(
            status_code=500, detail="invalid_stored_path"
        ) from exc
    return candidate


def _parse_byte_range(header: str, file_size: int) -> tuple[int, int]:
    if file_size <= 0:
        raise ValueError("empty file")
    unit, separator, specification = header.partition("=")
    if (
        not separator
        or unit.strip().casefold() != "bytes"
        or "," in specification
    ):
        raise ValueError("unsupported range")

    start_text, dash, end_text = specification.strip().partition("-")
    if not dash:
        raise ValueError("invalid range")
    try:
        if not start_text:
            suffix_length = int(end_text)
            if suffix_length <= 0:
                raise ValueError("invalid suffix")
            start = max(0, file_size - suffix_length)
            end = file_size - 1
        else:
            start = int(start_text)
            end = int(end_text) if end_text else file_size - 1
    except ValueError as exc:
        raise ValueError("invalid range numbers") from exc

    if start < 0 or start >= file_size or end < start:
        raise ValueError("range outside file")
    return start, min(end, file_size - 1)


async def _stream_file_range(
    path: Path,
    start: int,
    length: int,
    request: Request,
) -> AsyncIterator[bytes]:
    handle = await asyncio.to_thread(path.open, "rb")
    try:
        await asyncio.to_thread(handle.seek, start)
        remaining = length
        while remaining > 0:
            if await request.is_disconnected():
                break
            block = await asyncio.to_thread(
                handle.read, min(1024 * 1024, remaining)
            )
            if not block:
                break
            remaining -= len(block)
            yield block
    finally:
        await asyncio.to_thread(handle.close)

