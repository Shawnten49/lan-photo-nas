from __future__ import annotations

from typing import Optional

from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Query
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from ..archive_service import ArchiveServiceError, archive_rule_payload
from ..auth import get_current_user
from ..database import get_session
from ..models import ArchiveRule, User
from ..schemas import ArchiveRuleCreate, ArchiveRuleResponse
from ..services import archive_service


router = APIRouter(prefix="/api/rules", tags=["archive-rules"])


@router.post("", response_model=ArchiveRuleResponse, status_code=201)
async def create_archive_rule(
    payload: ArchiveRuleCreate,
    background_tasks: BackgroundTasks,
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
) -> ArchiveRuleResponse:
    owner_id = (
        payload.user_id
        if current_user.is_admin and payload.user_id is not None
        else current_user.id
    )
    if current_user.is_admin and payload.user_id is not None:
        owner = await session.get(User, payload.user_id)
        if owner is None:
            raise HTTPException(status_code=404, detail="user_not_found")
    try:
        folder_name = await archive_service.validate_new_rule(
            session,
            user_id=owner_id,
            folder_name=payload.folder_name,
            start_date=payload.start_date,
            end_date=payload.end_date or payload.start_date,
        )
    except ArchiveServiceError as exc:
        raise HTTPException(
            status_code=exc.status_code, detail=exc.message
        ) from exc

    rule = ArchiveRule(
        user_id=owner_id,
        folder_name=folder_name,
        start_date=payload.start_date,
        end_date=payload.end_date or payload.start_date,
    )
    session.add(rule)
    await session.commit()
    await session.refresh(rule)
    if payload.apply_immediately:
        background_tasks.add_task(
            archive_service.apply_rule_in_new_session,
            rule.id,
        )
    return ArchiveRuleResponse(**archive_rule_payload(rule))


@router.get("", response_model=list[ArchiveRuleResponse])
async def list_archive_rules(
    session: AsyncSession = Depends(get_session),
    current_user: User = Depends(get_current_user),
    user_id: Optional[int] = Query(default=None, gt=0),
) -> list[ArchiveRuleResponse]:
    owner_id = (
        user_id
        if current_user.is_admin and user_id is not None
        else current_user.id
    )
    rules = (
        await session.scalars(
            select(ArchiveRule)
            .where(ArchiveRule.user_id == owner_id)
            .order_by(
                ArchiveRule.start_date.desc(),
                ArchiveRule.created_at.desc(),
            )
        )
    ).all()
    return [ArchiveRuleResponse(**archive_rule_payload(rule)) for rule in rules]

