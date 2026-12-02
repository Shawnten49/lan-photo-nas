from __future__ import annotations

import logging
from pathlib import Path
from typing import Optional

from fastapi import APIRouter, Body, Depends, HTTPException, Query
from fastapi.responses import FileResponse, JSONResponse
from sqlalchemy.ext.asyncio import AsyncSession

from .. import ai_capabilities
from ..auth import get_current_user
from ..config import FACE_AVATARS_DIR
from ..database import get_session
from ..face_cluster_service import FaceClusterError
from ..face_service import FaceScanState
from ..models import MediaFace, MediaItem, User
from ..schemas import (
    FaceClusterDetachRequest,
    FaceClusterDetachResponse,
    FaceClusterMediaPageResponse,
    FaceClusterMergeRequest,
    FaceClusterResponse,
    FaceClusterRunRequest,
    FaceClusterRunResponse,
    FaceClusterUpdateRequest,
    FaceScanRequest,
    FaceScanStatusResponse,
)
from ..services import face_cluster_service, face_scan_service


router = APIRouter(prefix="/api/faces", tags=["faces"])
logger = logging.getLogger(__name__)


@router.post(
    "/scan",
    response_model=FaceScanStatusResponse,
    status_code=202,
)
async def start_face_scan(
    payload: Optional[FaceScanRequest] = Body(default=None),
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> FaceScanStatusResponse:
    if not ai_capabilities.AI_FACE_ENABLED:
        return _ai_disabled_response()
    owner_id = await _resolve_owner(
        session,
        current_user,
        payload.user_id if payload else None,
    )
    state = await face_scan_service.start_scan(owner_id)
    pending = await face_scan_service.pending_count(session, owner_id)
    return _scan_response(state, pending)


@router.get("/scan/status", response_model=FaceScanStatusResponse)
async def get_face_scan_status(
    user_id: Optional[int] = Query(default=None, gt=0),
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> FaceScanStatusResponse | JSONResponse:
    if not ai_capabilities.AI_FACE_ENABLED:
        return _ai_disabled_response()
    owner_id = await _resolve_owner(session, current_user, user_id)
    state = face_scan_service.get_state(owner_id)
    pending = await face_scan_service.pending_count(session, owner_id)
    if state is None:
        return FaceScanStatusResponse(
            job_id=None,
            user_id=owner_id,
            status="idle",
            total_items=0,
            processed_items=0,
            succeeded_items=0,
            no_face_items=0,
            faces_detected=0,
            failed_items=0,
            pending_items=pending,
            progress_percent=0.0,
            current_media_id=None,
            current_file_name=None,
            error_message=None,
            errors=[],
            providers=face_scan_service.diagnostic_providers(),
            started_at=None,
            finished_at=None,
        )
    return _scan_response(state, pending)


@router.post("/cluster", response_model=FaceClusterRunResponse)
async def cluster_faces(
    payload: Optional[FaceClusterRunRequest] = Body(default=None),
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> dict:
    if not ai_capabilities.AI_FACE_ENABLED:
        return _ai_disabled_response()
    owner_id = await _resolve_owner(
        session,
        current_user,
        payload.user_id if payload else None,
    )
    try:
        return await face_cluster_service.cluster_user(
            session,
            user_id=owner_id,
        )
    except Exception as exc:
        logger.exception("Face clustering failed for user %s", owner_id)
        raise HTTPException(
            status_code=500,
            detail="face_clustering_failed",
        ) from exc


@router.get(
    "/clusters",
    response_model=list[FaceClusterResponse],
)
async def list_face_clusters(
    include_hidden: bool = Query(default=False),
    user_id: Optional[int] = Query(default=None, gt=0),
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> list[dict]:
    if not ai_capabilities.AI_FACE_ENABLED:
        return []
    owner_id = await _resolve_owner(session, current_user, user_id)
    return await face_cluster_service.list_clusters(
        session,
        user_id=owner_id,
        include_hidden=include_hidden,
    )


@router.get(
    "/clusters/{cluster_id}/media",
    response_model=FaceClusterMediaPageResponse,
)
async def list_face_cluster_media(
    cluster_id: int,
    page: int = Query(default=1, ge=1),
    page_size: int = Query(default=50, ge=1, le=200),
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> dict:
    if not ai_capabilities.AI_FACE_ENABLED:
        return {
            "cluster_id": cluster_id,
            "total": 0,
            "page": page,
            "page_size": page_size,
            "total_pages": 0,
            "items": [],
        }
    try:
        return await face_cluster_service.list_cluster_media(
            session,
            current_user=current_user,
            cluster_id=cluster_id,
            page=page,
            page_size=page_size,
        )
    except FaceClusterError as exc:
        raise HTTPException(
            status_code=exc.status_code,
            detail=exc.message,
        ) from exc


@router.patch(
    "/clusters/{cluster_id}",
    response_model=FaceClusterResponse,
)
async def update_face_cluster(
    cluster_id: int,
    payload: FaceClusterUpdateRequest,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> dict:
    if not ai_capabilities.AI_FACE_ENABLED:
        return _ai_disabled_response()
    try:
        return await face_cluster_service.update_cluster(
            session,
            current_user=current_user,
            cluster_id=cluster_id,
            name=payload.name,
            cover_face_id=payload.cover_face_id,
            is_hidden=payload.is_hidden,
        )
    except FaceClusterError as exc:
        raise HTTPException(
            status_code=exc.status_code,
            detail=exc.message,
        ) from exc


@router.post(
    "/clusters/merge",
    response_model=FaceClusterResponse,
)
async def merge_face_clusters(
    payload: FaceClusterMergeRequest,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> dict:
    if not ai_capabilities.AI_FACE_ENABLED:
        return _ai_disabled_response()
    try:
        return await face_cluster_service.merge_clusters(
            session,
            current_user=current_user,
            source_cluster_ids=payload.source_cluster_ids,
            target_cluster_id=payload.target_cluster_id,
        )
    except FaceClusterError as exc:
        raise HTTPException(
            status_code=exc.status_code,
            detail=exc.message,
        ) from exc


@router.post(
    "/clusters/{cluster_id}/detach",
    response_model=FaceClusterDetachResponse,
)
async def detach_faces_from_cluster(
    cluster_id: int,
    payload: FaceClusterDetachRequest,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> dict:
    if not ai_capabilities.AI_FACE_ENABLED:
        return _ai_disabled_response()
    try:
        return await face_cluster_service.detach_faces(
            session,
            current_user=current_user,
            cluster_id=cluster_id,
            face_ids=payload.face_ids,
            action=payload.action,
        )
    except FaceClusterError as exc:
        raise HTTPException(
            status_code=exc.status_code,
            detail=exc.message,
        ) from exc


@router.get("/avatars/{face_id}", include_in_schema=False)
async def get_face_avatar(
    face_id: int,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> FileResponse:
    if not ai_capabilities.AI_FACE_ENABLED:
        raise HTTPException(status_code=404, detail="face_avatar_not_found")
    face = await session.get(MediaFace, face_id)
    if face is None or not face.avatar_path:
        raise HTTPException(status_code=404, detail="face_avatar_not_found")
    media = await session.get(MediaItem, face.media_id)
    if (
        media is None
        or (
            not current_user.is_admin
            and media.user_id != current_user.id
        )
    ):
        raise HTTPException(status_code=404, detail="face_avatar_not_found")

    relative = Path(face.avatar_path)
    if relative.is_absolute() or ".." in relative.parts:
        raise HTTPException(status_code=404, detail="face_avatar_not_found")
    try:
        root = FACE_AVATARS_DIR.resolve()
        avatar_path = (root / relative).resolve()
        avatar_path.relative_to(root)
    except (OSError, ValueError) as exc:
        raise HTTPException(
            status_code=404,
            detail="face_avatar_not_found",
        ) from exc
    if not avatar_path.is_file():
        raise HTTPException(status_code=404, detail="face_avatar_not_found")
    return FileResponse(
        avatar_path,
        media_type="image/jpeg",
        headers={"Cache-Control": "private, max-age=3600"},
    )


async def _resolve_owner(
    session: AsyncSession,
    current_user: User,
    requested_user_id: int | None,
) -> int:
    if current_user.is_admin and requested_user_id is not None:
        owner = await session.get(User, requested_user_id)
        if owner is None:
            raise HTTPException(status_code=404, detail="user_not_found")
        return owner.id
    return current_user.id


def _ai_disabled_response() -> JSONResponse:
    return JSONResponse(
        status_code=400,
        content=ai_capabilities.face_disabled_payload(),
    )


def _scan_response(
    state: FaceScanState,
    pending: int,
) -> FaceScanStatusResponse:
    return FaceScanStatusResponse(
        job_id=state.job_id,
        user_id=state.user_id,
        status=state.status,
        total_items=state.total_items,
        processed_items=state.processed_items,
        succeeded_items=state.succeeded_items,
        no_face_items=state.no_face_items,
        faces_detected=state.faces_detected,
        failed_items=state.failed_items,
        pending_items=pending,
        progress_percent=state.progress_percent,
        current_media_id=state.current_media_id,
        current_file_name=state.current_file_name,
        error_message=state.error_message,
        errors=state.errors,
        providers=face_scan_service.diagnostic_providers(),
        started_at=state.started_at,
        finished_at=state.finished_at,
    )
