from __future__ import annotations

import asyncio

from fastapi import APIRouter, Depends
from fastapi.responses import JSONResponse
from sqlalchemy.ext.asyncio import AsyncSession

from ..auth import get_current_user
from ..database import get_session
from ..license_manager import (
    LicenseStorageError,
    LicenseValidationError,
    get_license_status,
    verify_license_key,
)
from ..models import User
from ..schemas import LicenseActivateRequest, LicenseStatusResponse


router = APIRouter(prefix="/api/license", tags=["license"])


@router.get("/status", response_model=LicenseStatusResponse)
async def license_status(
    session: AsyncSession = Depends(get_session),
    _user: User = Depends(get_current_user),
) -> LicenseStatusResponse:
    return LicenseStatusResponse(**await get_license_status(session))


@router.post("/activate", response_model=LicenseStatusResponse)
async def activate_license(
    payload: LicenseActivateRequest,
    session: AsyncSession = Depends(get_session),
    _user: User = Depends(get_current_user),
) -> LicenseStatusResponse | JSONResponse:
    try:
        await asyncio.to_thread(verify_license_key, payload.license_key)
    except LicenseValidationError as exc:
        return JSONResponse(
            status_code=400,
            content={
                "error": "invalid_license_key",
                "message": str(exc),
            },
        )
    except LicenseStorageError as exc:
        return JSONResponse(
            status_code=500,
            content={
                "error": "license_storage_error",
                "message": str(exc),
            },
        )
    return LicenseStatusResponse(**await get_license_status(session))
