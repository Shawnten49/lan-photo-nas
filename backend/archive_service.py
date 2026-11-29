from __future__ import annotations

import asyncio
import logging
import os
import re
from datetime import date, datetime
from pathlib import Path

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from .config import PICTURES_DIR
from .database import AsyncSessionLocal
from .models import ArchiveRule, MediaItem, User


logger = logging.getLogger(__name__)

_RULE_FOLDER_PATTERN = re.compile(
    r"^\d{8}(?:[-_]?[\w\u4e00-\u9fff-]+)?$",
    re.UNICODE,
)


class ArchiveServiceError(Exception):
    def __init__(self, message: str, status_code: int = 422) -> None:
        super().__init__(message)
        self.message = message
        self.status_code = status_code


def default_folder_name(taken_at: datetime) -> str:
    return taken_at.strftime("%Y%m")


def validate_rule_folder_name(folder_name: str, start_date: date) -> str:
    normalized = folder_name.strip()
    if not normalized:
        raise ArchiveServiceError("folder_name cannot be blank")
    if not _RULE_FOLDER_PATTERN.fullmatch(normalized):
        raise ArchiveServiceError(
            "folder_name must start with YYYYMMDD and contain only "
            "letters, numbers, CJK characters, hyphens or underscores"
        )
    if not normalized.startswith(start_date.strftime("%Y%m%d")):
        raise ArchiveServiceError(
            "folder_name must start with start_date formatted as YYYYMMDD"
        )
    if len(normalized.encode("utf-8")) > 255:
        raise ArchiveServiceError("folder_name is too long")
    return normalized


async def resolve_target_folder(
    session: AsyncSession,
    user_id: int,
    taken_at: datetime,
) -> str:
    media_date = taken_at.date()
    rule = await session.scalar(
        select(ArchiveRule)
        .where(
            ArchiveRule.start_date <= media_date,
            ArchiveRule.end_date >= media_date,
            ArchiveRule.user_id == user_id,
        )
        .order_by(
            ArchiveRule.start_date.desc(),
            ArchiveRule.created_at.desc(),
            ArchiveRule.id.desc(),
        )
        .limit(1)
    )
    return rule.folder_name if rule is not None else default_folder_name(taken_at)


def resolve_target_folder_value(
    rules: list[ArchiveRule],
    taken_at: datetime,
) -> str:
    media_date = taken_at.date()
    matching = [
        rule for rule in rules
        if rule.start_date <= media_date <= rule.end_date
    ]
    if not matching:
        return default_folder_name(taken_at)
    selected = sorted(
        matching,
        key=lambda rule: (
            rule.start_date,
            rule.created_at,
            rule.id,
        ),
        reverse=True,
    )[0]
    return selected.folder_name


class ArchiveService:
    def __init__(self) -> None:
        self._apply_lock = asyncio.Lock()

    async def validate_new_rule(
        self,
        session: AsyncSession,
        *,
        user_id: int,
        folder_name: str,
        start_date: date,
        end_date: date,
    ) -> str:
        normalized = validate_rule_folder_name(folder_name, start_date)
        if end_date < start_date:
            raise ArchiveServiceError("end_date cannot be earlier than start_date")
        duplicate = await session.scalar(
            select(ArchiveRule.id).where(
                ArchiveRule.folder_name == normalized
            ).where(
                ArchiveRule.user_id == user_id
            )
        )
        if duplicate is not None:
            raise ArchiveServiceError(
                "folder_name already exists", status_code=409
            )
        overlap = await session.scalar(
            select(ArchiveRule.id)
            .where(
                ArchiveRule.start_date <= end_date,
                ArchiveRule.end_date >= start_date,
                ArchiveRule.user_id == user_id,
            )
            .limit(1)
        )
        if overlap is not None:
            raise ArchiveServiceError(
                "archive rule date range overlaps an existing rule",
                status_code=409,
            )
        return normalized

    async def apply_rule_in_new_session(self, rule_id: int) -> None:
        async with AsyncSessionLocal() as session:
            rule = await session.get(ArchiveRule, rule_id)
            if rule is None:
                logger.warning("Archive rule %s no longer exists", rule_id)
                return
            await self.apply_rule(session, rule)

    async def apply_rule(
        self,
        session: AsyncSession,
        rule: ArchiveRule,
    ) -> dict[str, int]:
        async with self._apply_lock:
            user = await session.get(User, rule.user_id)
            if user is None:
                raise ValueError(f"Archive rule owner {rule.user_id} no longer exists")
            start = datetime.combine(
                rule.start_date,
                datetime.min.time(),
            )
            end = datetime.combine(
                rule.end_date,
                datetime.max.time(),
            )
            candidates = (
                await session.scalars(
                    select(MediaItem).where(
                        MediaItem.storage_type == "mac_local",
                        MediaItem.user_id == rule.user_id,
                        MediaItem.taken_at >= start,
                        MediaItem.taken_at <= end,
                    )
                )
            ).all()

            moved = 0
            skipped = 0
            failed = 0
            for media in candidates:
                default_folder = default_folder_name(media.taken_at)
                if (
                    media.folder_name == rule.folder_name
                    or media.folder_name != default_folder
                ):
                    skipped += 1
                    continue
                try:
                    await self._move_media_to_folder(
                        session,
                        media,
                        rule.folder_name,
                        user.username,
                    )
                    moved += 1
                except Exception:
                    await session.rollback()
                    failed += 1
                    logger.exception(
                        "Failed to apply archive rule %s to media %s",
                        rule.folder_name,
                        media.id,
                    )
            return {"moved": moved, "skipped": skipped, "failed": failed}

    async def _move_media_to_folder(
        self,
        session: AsyncSession,
        media: MediaItem,
        folder_name: str,
        username: str,
    ) -> None:
        source = _safe_join(PICTURES_DIR, media.relative_path)
        if not source.is_file() and not source.is_symlink():
            raise FileNotFoundError(media.relative_path)

        target_dir = PICTURES_DIR / username / folder_name
        await asyncio.to_thread(target_dir.mkdir, parents=True, exist_ok=True)
        target = await asyncio.to_thread(
            _unique_destination,
            target_dir,
            media.file_name,
            media.file_hash,
        )
        old_relative_path = media.relative_path
        old_folder_name = media.folder_name
        await asyncio.to_thread(os.replace, source, target)
        media.relative_path = target.relative_to(PICTURES_DIR).as_posix()
        media.folder_name = folder_name
        try:
            await session.commit()
        except Exception:
            await session.rollback()
            if target.exists() and not source.exists():
                await asyncio.to_thread(os.replace, target, source)
            media.relative_path = old_relative_path
            media.folder_name = old_folder_name
            raise


def archive_rule_payload(rule: ArchiveRule) -> dict[str, object]:
    return {
        "id": rule.id,
        "folder_name": rule.folder_name,
        "start_date": rule.start_date,
        "end_date": rule.end_date,
        "created_at": rule.created_at,
        "user_id": rule.user_id,
    }


def _unique_destination(
    directory: Path,
    file_name: str,
    file_hash: str,
) -> Path:
    safe_name = _safe_file_name(file_name)
    destination = directory / safe_name
    if not destination.exists() and not destination.is_symlink():
        return destination
    stem = destination.stem
    suffix = destination.suffix
    destination = directory / f"{stem}_{file_hash[:8]}{suffix}"
    counter = 2
    while destination.exists() or destination.is_symlink():
        destination = directory / f"{stem}_{file_hash[:8]}_{counter}{suffix}"
        counter += 1
    return destination


def _safe_file_name(file_name: str) -> str:
    name = Path(file_name).name.replace("\x00", "").strip()
    if name in {"", ".", ".."}:
        return "media"
    encoded = name.encode("utf-8")
    return (
        name
        if len(encoded) <= 220
        else encoded[:220].decode("utf-8", errors="ignore")
    )


def _safe_join(root: Path, relative_path: str) -> Path:
    relative = Path(relative_path)
    if relative.is_absolute() or ".." in relative.parts:
        raise ValueError(f"unsafe relative path: {relative_path}")
    root_absolute = root.absolute()
    candidate = Path(os.path.normpath(root_absolute / relative))
    try:
        candidate.relative_to(root_absolute)
    except ValueError as exc:
        raise ValueError(f"unsafe relative path: {relative_path}") from exc
    return candidate

