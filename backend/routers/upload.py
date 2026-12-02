from __future__ import annotations

from typing import Annotated, Any

from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile
from fastapi.responses import JSONResponse
from sqlalchemy.ext.asyncio import AsyncSession

from ..auth import get_current_user
from ..database import get_session
from ..license_manager import (
    TRIAL_LIMIT,
    TRIAL_LIMIT_ERROR,
    get_license_status,
)
from ..media_processor import MediaProcessingError
from ..models import User
from ..schemas import (
    UploadChunkResponse,
    UploadCompleteResponse,
    UploadInitRequest,
)
from ..services import upload_coordinator
from ..upload_service import TrialLimitReachedError, UploadServiceError


router = APIRouter(prefix="/api/upload", tags=["upload"])


@router.post("/init")
async def initialize_upload(
    payload: UploadInitRequest,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> Any:
    license_status = await get_license_status(session)
    if (
        not license_status["is_pro"]
        and license_status["current_count"] >= TRIAL_LIMIT
    ):
        return JSONResponse(status_code=402, content=TRIAL_LIMIT_ERROR)
    try:
        return await upload_coordinator.initialize(
            session,
            user_id=current_user.id,
            file_hash=payload.file_hash,
            file_name=payload.file_name,
            total_size=payload.total_size,
            chunk_size=payload.chunk_size,
            taken_at=payload.taken_at,
        )
    except TrialLimitReachedError:
        return JSONResponse(status_code=402, content=TRIAL_LIMIT_ERROR)
    except (UploadServiceError, MediaProcessingError) as exc:
        status_code = (
            exc.status_code if isinstance(exc, UploadServiceError) else 422
        )
        message = (
            exc.message if isinstance(exc, UploadServiceError) else str(exc)
        )
        raise HTTPException(status_code=status_code, detail=message) from exc


@router.post("/chunk", response_model=UploadChunkResponse)
async def upload_chunk(
    task_id: Annotated[str, Form(min_length=1)],
    chunk_index: Annotated[int, Form(ge=0)],
    file: Annotated[UploadFile, File()],
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> dict[str, Any]:
    try:
        return await upload_coordinator.receive_chunk(
            session,
            user_id=current_user.id,
            task_id=task_id,
            chunk_index=chunk_index,
            upload=file,
        )
    except UploadServiceError as exc:
        raise HTTPException(
            status_code=exc.status_code, detail=exc.message
        ) from exc
    finally:
        await file.close()


@router.post("/complete", response_model=UploadCompleteResponse)
async def complete_upload(
    task_id: Annotated[str, Form(min_length=1)],
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> Any:
    try:
        media = await upload_coordinator.complete(
            session,
            user_id=current_user.id,
            task_id=task_id,
        )
    except TrialLimitReachedError:
        return JSONResponse(status_code=402, content=TRIAL_LIMIT_ERROR)
    except UploadServiceError as exc:
        raise HTTPException(
            status_code=exc.status_code, detail=exc.message
        ) from exc
    return {
        "status": "completed",
        "media_id": media.id,
        "file_hash": media.file_hash,
        "taken_at": media.taken_at,
    }

