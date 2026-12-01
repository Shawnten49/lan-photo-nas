from __future__ import annotations

import json

from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import JSONResponse
from sqlalchemy.ext.asyncio import AsyncSession

from ..admin_service import AdminServiceError
from ..auth import get_current_admin
from ..database import get_session
from ..license_manager import PRO_FEATURE_ERROR, get_license_status
from ..models import AdminJob, User
from ..schemas import (
    AdminJobResponse,
    AdminMigrateRequest,
    AdminScanRequest,
)
from ..services import admin_job_service


router = APIRouter(prefix="/api/admin", tags=["admin"])


@router.post(
    "/scan_legacy",
    response_model=AdminJobResponse,
    status_code=202,
)
async def scan_legacy(
    payload: AdminScanRequest,
    session: AsyncSession = Depends(get_session),
    admin: User = Depends(get_current_admin),
) -> AdminJobResponse | JSONResponse:
    license_status = await get_license_status(session)
    if not license_status["is_pro"]:
        return JSONResponse(status_code=402, content=PRO_FEATURE_ERROR)
    try:
        job = await admin_job_service.create_scan_job(
            session,
            path=payload.path,
            user_id=payload.user_id or admin.id,
        )
    except AdminServiceError as exc:
        raise HTTPException(
            status_code=exc.status_code, detail=exc.message
        ) from exc
    return _job_response(job)


@router.post(
    "/migrate_to_disk",
    response_model=AdminJobResponse,
    status_code=202,
)
async def migrate_to_disk(
    payload: AdminMigrateRequest,
    session: AsyncSession = Depends(get_session),
    _admin: User = Depends(get_current_admin),
) -> AdminJobResponse | JSONResponse:
    license_status = await get_license_status(session)
    if not license_status["is_pro"]:
        return JSONResponse(status_code=402, content=PRO_FEATURE_ERROR)
    try:
        job = await admin_job_service.create_migration_job(
            session,
            disk_uuid=payload.disk_uuid,
            media_ids=payload.media_ids,
            year=payload.year,
            month=payload.month,
            folder_name=payload.folder_name,
            user_id=payload.user_id,
        )
    except AdminServiceError as exc:
        raise HTTPException(
            status_code=exc.status_code, detail=exc.message
        ) from exc
    return _job_response(job)


@router.get("/jobs/{job_id}", response_model=AdminJobResponse)
async def get_admin_job(
    job_id: str,
    session: AsyncSession = Depends(get_session),
    _admin: User = Depends(get_current_admin),
) -> AdminJobResponse:
    job = await admin_job_service.get_job(session, job_id)
    if job is None:
        raise HTTPException(status_code=404, detail="admin_job_not_found")
    return _job_response(job)


def _job_response(job: AdminJob) -> AdminJobResponse:
    terminal = job.status in {
        "completed",
        "completed_with_errors",
        "failed",
        "cancelled",
    }
    if terminal:
        progress = 100.0
    elif job.total_items > 0:
        progress = round(
            min(100.0, job.processed_items * 100.0 / job.total_items), 2
        )
    else:
        progress = 0.0
    try:
        result = json.loads(job.result_json) if job.result_json else None
    except json.JSONDecodeError:
        result = {"raw": job.result_json}
    return AdminJobResponse(
        job_id=job.job_id,
        job_type=job.job_type,
        status=job.status,
        total_items=job.total_items,
        processed_items=job.processed_items,
        succeeded_items=job.succeeded_items,
        failed_items=job.failed_items,
        progress_percent=progress,
        current_path=job.current_path,
        error_message=job.error_message,
        result=result,
        created_at=job.created_at,
        started_at=job.started_at,
        finished_at=job.finished_at,
    )

