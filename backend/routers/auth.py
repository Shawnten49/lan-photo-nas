from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from ..auth import (
    authenticate_password,
    create_access_token,
    get_current_admin,
    get_current_user,
)
from ..database import get_session
from ..models import User
from ..password_utils import hash_password
from ..schemas import (
    LoginRequest,
    LoginResponse,
    PasswordResetRequest,
    PublicUserResponse,
    UserCreateRequest,
    UserResponse,
)


router = APIRouter(prefix="/api/auth", tags=["auth"])


def _user_response(user: User) -> UserResponse:
    return UserResponse(
        id=user.id,
        username=user.username,
        display_name=user.display_name,
        is_admin=user.is_admin,
    )


@router.get("/users", response_model=list[PublicUserResponse])
async def list_users(
    session: AsyncSession = Depends(get_session),
) -> list[PublicUserResponse]:
    users = (
        await session.scalars(select(User).order_by(User.id))
    ).all()
    return [
            PublicUserResponse(
            id=user.id,
            username=user.username,
            display_name=user.display_name,
        )
        for user in users
    ]


@router.post("/login", response_model=LoginResponse)
async def login(
    payload: LoginRequest,
    session: AsyncSession = Depends(get_session),
) -> LoginResponse:
    user = await session.scalar(
        select(User).where(User.username == payload.username)
    )
    if user is None or not authenticate_password(user, payload.password):
        raise HTTPException(status_code=401, detail="invalid_username_or_password")
    return LoginResponse(
        access_token=create_access_token(user),
        user=_user_response(user),
    )


@router.get("/me", response_model=UserResponse)
async def current_user(
    user: User = Depends(get_current_user),
) -> UserResponse:
    return _user_response(user)


@router.post("/users", response_model=UserResponse, status_code=201)
async def create_user(
    payload: UserCreateRequest,
    _admin: User = Depends(get_current_admin),
    session: AsyncSession = Depends(get_session),
) -> UserResponse:
    user = User(
        username=payload.username.strip(),
        display_name=payload.display_name.strip(),
        password_hash=hash_password(payload.password),
        is_admin=False,
    )
    session.add(user)
    try:
        await session.commit()
    except IntegrityError as exc:
        await session.rollback()
        raise HTTPException(status_code=409, detail="username_already_exists") from exc
    await session.refresh(user)
    return _user_response(user)


@router.patch("/users/{user_id}/password", response_model=UserResponse)
async def reset_password(
    user_id: int,
    payload: PasswordResetRequest,
    _admin: User = Depends(get_current_admin),
    session: AsyncSession = Depends(get_session),
) -> UserResponse:
    user = await session.get(User, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="user_not_found")
    user.password_hash = hash_password(payload.password)
    await session.commit()
    return _user_response(user)
