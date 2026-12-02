from __future__ import annotations

import asyncio
import logging
import uuid
from dataclasses import dataclass, field
from datetime import datetime
from pathlib import Path
from typing import Literal

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from .config import THUMBNAILS_DIR
from .database import AsyncSessionLocal
from .face_avatar_service import FaceAvatarService
from .face_extractor import FaceExtractor, FaceExtractionError
from .models import MediaFace, MediaItem, StorageDisk, utc_now_naive


logger = logging.getLogger(__name__)
_PAGE_SIZE = 50

FaceScanStatus = Literal[
    "idle",
    "queued",
    "running",
    "completed",
    "completed_with_errors",
    "failed",
    "cancelled",
]


@dataclass
class FaceScanState:
    user_id: int
    job_id: str | None = None
    status: FaceScanStatus = "idle"
    total_items: int = 0
    processed_items: int = 0
    succeeded_items: int = 0
    no_face_items: int = 0
    faces_detected: int = 0
    failed_items: int = 0
    current_media_id: int | None = None
    current_file_name: str | None = None
    error_message: str | None = None
    started_at: datetime | None = None
    finished_at: datetime | None = None
    errors: list[str] = field(default_factory=list)

    @property
    def progress_percent(self) -> float:
        if self.status in {"completed", "completed_with_errors"}:
            return 100.0
        if self.total_items <= 0:
            return 0.0
        return round(
            min(100.0, self.processed_items * 100.0 / self.total_items),
            2,
        )


class FaceScanService:
    """Run one bounded face scan per member and expose live progress."""

    def __init__(
        self,
        extractor: FaceExtractor,
        avatar_service: FaceAvatarService | None = None,
    ) -> None:
        self.extractor = extractor
        self.avatar_service = avatar_service or FaceAvatarService()
        self._tasks: dict[int, asyncio.Task[None]] = {}
        self._states: dict[int, FaceScanState] = {}
        self._start_lock = asyncio.Lock()

    @property
    def providers(self) -> list[str]:
        return self.extractor.providers

    def diagnostic_providers(self) -> list[str]:
        try:
            return self.extractor.providers
        except FaceExtractionError:
            return []

    async def start_scan(self, user_id: int) -> FaceScanState:
        async with self._start_lock:
            existing_task = self._tasks.get(user_id)
            if existing_task is not None and not existing_task.done():
                return self._states[user_id]

            state = FaceScanState(
                user_id=user_id,
                job_id=str(uuid.uuid4()),
                status="queued",
            )
            self._states[user_id] = state
            task = asyncio.create_task(
                self._run_scan(state),
                name=f"face-scan-user-{user_id}",
            )
            self._tasks[user_id] = task
            task.add_done_callback(
                lambda completed, owner_id=user_id: self._cleanup_task(
                    owner_id, completed
                )
            )
            return state

    def get_state(self, user_id: int) -> FaceScanState | None:
        return self._states.get(user_id)

    async def pending_count(
        self,
        session: AsyncSession,
        user_id: int,
    ) -> int:
        return int(
            (
                await session.scalar(
                    select(func.count())
                    .select_from(MediaItem)
                    .where(
                        MediaItem.user_id == user_id,
                        MediaItem.media_type == "image",
                        MediaItem.face_scanned.is_(False),
                    )
                )
            )
            or 0
        )

    async def shutdown(self) -> None:
        tasks = list(self._tasks.values())
        for task in tasks:
            task.cancel()
        if tasks:
            await asyncio.gather(*tasks, return_exceptions=True)

    def _cleanup_task(
        self,
        user_id: int,
        task: asyncio.Task[None],
    ) -> None:
        if self._tasks.get(user_id) is task:
            self._tasks.pop(user_id, None)
        if not task.cancelled():
            try:
                task.exception()
            except Exception:
                pass

    async def _run_scan(self, state: FaceScanState) -> None:
        state.status = "running"
        state.started_at = utc_now_naive()
        try:
            async with AsyncSessionLocal() as session:
                max_media_id = await session.scalar(
                    select(func.max(MediaItem.id)).where(
                        MediaItem.user_id == state.user_id,
                        MediaItem.media_type == "image",
                        MediaItem.face_scanned.is_(False),
                    )
                )
                state.total_items = await self.pending_count(
                    session, state.user_id
                )
                if max_media_id is None or state.total_items == 0:
                    state.status = "completed"
                    state.finished_at = utc_now_naive()
                    return

                await asyncio.to_thread(self.extractor.ensure_ready)
                last_media_id = 0
                while last_media_id < int(max_media_id):
                    media_rows = (
                        await session.execute(
                            select(
                                MediaItem.id,
                                MediaItem.file_name,
                                MediaItem.thumb_path,
                            )
                            .where(
                                MediaItem.user_id == state.user_id,
                                MediaItem.media_type == "image",
                                MediaItem.face_scanned.is_(False),
                                MediaItem.id > last_media_id,
                                MediaItem.id <= max_media_id,
                            )
                            .order_by(MediaItem.id)
                            .limit(_PAGE_SIZE)
                        )
                    ).all()
                    if not media_rows:
                        break

                    for media_id, file_name, thumb_path in media_rows:
                        last_media_id = media_id
                        state.current_media_id = media_id
                        state.current_file_name = file_name
                        try:
                            media = await session.get(MediaItem, media_id)
                            if media is None:
                                raise FaceExtractionError(
                                    "media record disappeared during scan"
                                )
                            thumbnail = self._thumbnail_path(thumb_path)
                            faces = await asyncio.to_thread(
                                self.extractor.extract,
                                thumbnail,
                            )
                            media_faces: list[MediaFace] = []
                            for extracted in faces:
                                media_face = MediaFace(
                                    media_id=media.id,
                                    cluster_id=None,
                                    bbox_x1=extracted.bbox_x1,
                                    bbox_y1=extracted.bbox_y1,
                                    bbox_x2=extracted.bbox_x2,
                                    bbox_y2=extracted.bbox_y2,
                                    det_score=extracted.det_score,
                                    embedding=extracted.embedding,
                                    created_at=utc_now_naive(),
                                )
                                session.add(media_face)
                                media_faces.append(media_face)
                            if media_faces:
                                await session.flush()
                                disk = (
                                    await session.get(
                                        StorageDisk,
                                        media.disk_uuid,
                                    )
                                    if media.disk_uuid
                                    else None
                                )
                                for media_face in media_faces:
                                    try:
                                        generated = await asyncio.to_thread(
                                            self.avatar_service.generate_for_face,
                                            media,
                                            media_face,
                                            disk,
                                        )
                                        media_face.avatar_path = (
                                            generated.relative_path
                                        )
                                        media_face.is_hd_avatar = (
                                            generated.is_hd
                                        )
                                    except Exception:
                                        # Avatar fallback can be retried without
                                        # discarding valid face embeddings.
                                        logger.exception(
                                            "Avatar generation failed for "
                                            "media face %s",
                                            media_face.id,
                                        )
                            media.face_scanned = True
                            await session.commit()
                            state.succeeded_items += 1
                            state.faces_detected += len(faces)
                            if not faces:
                                state.no_face_items += 1
                        except Exception as exc:
                            await session.rollback()
                            state.failed_items += 1
                            self._record_error(
                                state,
                                file_name,
                                str(exc),
                            )
                        finally:
                            state.processed_items += 1

                state.current_media_id = None
                state.current_file_name = None
                state.status = (
                    "completed"
                    if state.failed_items == 0
                    else "completed_with_errors"
                )
                state.finished_at = utc_now_naive()
        except asyncio.CancelledError:
            state.status = "cancelled"
            state.finished_at = utc_now_naive()
            raise
        except Exception as exc:
            logger.exception(
                "Face scan %s failed for user %s",
                state.job_id,
                state.user_id,
            )
            state.status = "failed"
            state.error_message = str(exc)
            state.finished_at = utc_now_naive()

    @staticmethod
    def _thumbnail_path(relative_path: str) -> Path:
        relative = Path(relative_path)
        if relative.is_absolute() or ".." in relative.parts:
            raise FaceExtractionError("unsafe thumbnail path")
        root = THUMBNAILS_DIR.resolve()
        candidate = (root / relative).resolve()
        try:
            candidate.relative_to(root)
        except ValueError as exc:
            raise FaceExtractionError("thumbnail escapes storage root") from exc
        return candidate

    @staticmethod
    def _record_error(
        state: FaceScanState,
        file_name: str,
        message: str,
    ) -> None:
        state.error_message = f"{file_name}: {message}"
        state.errors.append(state.error_message)
        if len(state.errors) > 50:
            del state.errors[:-50]
