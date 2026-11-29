from __future__ import annotations

import os
import secrets
from datetime import datetime, timedelta, timezone

import jwt
from fastapi import Depends, HTTPException, Request, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from .config import JWT_SECRET_PATH, ensure_data_dirs
from .database import get_session
from .models import User
from .password_utils import verify_password


ALGORITHM = "HS256"
TOKEN_LIFETIME_DAYS = 3650
_bearer = HTTPBearer(auto_error=False)


def _load_secret() -> str:
    configured = os.getenv("LANPHOTO_JWT_SECRET")
    if configured:
        return configured
    ensure_data_dirs()
    if JWT_SECRET_PATH.is_file():
        return JWT_SECRET_PATH.read_text(encoding="utf-8").strip()
    secret = secrets.token_urlsafe(64)
    JWT_SECRET_PATH.write_text(secret + "\n", encoding="utf-8")
    os.chmod(JWT_SECRET_PATH, 0o600)
    return secret


JWT_SECRET = _load_secret()


def create_access_token(user: User) -> str:
    now = datetime.now(timezone.utc)
    return jwt.encode(
        {
            "sub": str(user.id),
            "username": user.username,
            "iat": now,
            "exp": now + timedelta(days=TOKEN_LIFETIME_DAYS),
        },
        JWT_SECRET,
        algorithm=ALGORITHM,
    )


def authenticate_password(user: User, password: str) -> bool:
    return verify_password(password, user.password_hash)


async def get_current_user(
    request: Request,
    credentials: HTTPAuthorizationCredentials | None = Depends(_bearer),
    session: AsyncSession = Depends(get_session),
) -> User:
    unauthorized = HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail="invalid_or_missing_token",
        headers={"WWW-Authenticate": "Bearer"},
    )
    token = (
        credentials.credentials
        if credentials is not None and credentials.scheme.casefold() == "bearer"
        else request.query_params.get("access_token")
    )
    if not token:
        raise unauthorized
    try:
        payload = jwt.decode(
            token,
            JWT_SECRET,
            algorithms=[ALGORITHM],
        )
        user_id = int(payload["sub"])
    except (jwt.PyJWTError, KeyError, TypeError, ValueError) as exc:
        raise unauthorized from exc
    user = await session.get(User, user_id)
    if user is None:
        raise unauthorized
    return user


async def get_current_admin(
    user: User = Depends(get_current_user),
) -> User:
    if not user.is_admin:
        raise HTTPException(status_code=403, detail="admin_required")
    return user
