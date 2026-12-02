from __future__ import annotations

import asyncio
import hashlib
import json
import logging
import os
import re
import shutil
import uuid
from datetime import datetime
from pathlib import Path
from typing import Any

from fastapi import UploadFile
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from .archive_service import resolve_target_folder
from .config import PICTURES_DIR, TEMP_DIR, THUMBNAILS_DIR
from .license_manager import TRIAL_LIMIT, TRIAL_LIMIT_ERROR, get_license_status
from .media_processor import MediaProcessor, MediaProcessingError, ProcessedMedia
from .models import MediaItem, UploadTask, User, utc_now_naive


logger = logging.getLogger(__name__)

_HASH_PATTERN = re.compile(r"^[a-fA-F0-9]{64}$")
_COPY_BUFFER_SIZE = 1024 * 1024


class UploadServiceError(Exception):
    def __init__(self, message: str, status_code: int = 400) -> None:
        super().__init__(message)
        self.message = message
        self.status_code = status_code


class TrialLimitReachedError(UploadServiceError):
    def __init__(self) -> None:
        super().__init__(TRIAL_LIMIT_ERROR["message"], 402)


class UploadCoordinator:
    def __init__(
        self,
        processor: MediaProcessor | None = None,
        temp_dir: Path | str = TEMP_DIR,
        pictures_dir: Path | str = PICTURES_DIR,
        thumbnails_dir: Path | str = THUMBNAILS_DIR,
    ) -> None:
        self.processor = processor or MediaProcessor()
        self.temp_dir = Path(temp_dir)
        self.pictures_dir = Path(pictures_dir)
        self.thumbnails_dir = Path(thumbnails_dir)
        self._locks: dict[str, asyncio.Lock] = {}

    async def initialize(
        self,
        session: AsyncSession,
        *,
        user_id: int,
        file_hash: str,
        file_name: str,
        total_size: int,
        chunk_size: int,
        taken_at: datetime | None,
    ) -> dict[str, Any]:
        file_hash = file_hash.lower()
        if not _HASH_PATTERN.fullmatch(file_hash):
            raise UploadServiceError("file_hash must be a SHA256 value", 422)
        self.processor.detect_media_type(file_name)

        async with self._lock_for(f"hash:{user_id}:{file_hash}"):
            media = await self._find_media_by_hash(session, user_id, file_hash)
            if media is not None:
                return {"status": "instant_completed", "media_id": media.id}

            task = await session.scalar(
                select(UploadTask)
                .where(
                    UploadTask.user_id == user_id,
                    UploadTask.file_hash == file_hash,
                    UploadTask.status.in_(("uploading", "merging")),
                )
                .order_by(UploadTask.created_at.desc())
                .limit(1)
            )
            if task is not None:
                chunks = self._present_chunks(task)
                serialized = json.dumps(chunks)
                if serialized != task.uploaded_chunks:
                    task.uploaded_chunks = serialized
                    await session.commit()
                return {
                    "status": "resuming",
                    "task_id": task.task_id,
                    "uploaded_chunks": chunks,
                }

            task_id = str(uuid.uuid4())
            task_dir = self.temp_dir / task_id
            await asyncio.to_thread(task_dir.mkdir, parents=True, exist_ok=False)
            metadata = {
                "file_name": file_name,
                "file_hash": file_hash,
                "total_size": total_size,
                "taken_at": taken_at.isoformat() if taken_at else None,
            }
            await asyncio.to_thread(
                (task_dir / "metadata.json").write_text,
                json.dumps(metadata, ensure_ascii=False, indent=2),
                "utf-8",
            )

            task = UploadTask(
                task_id=task_id,
                user_id=user_id,
                file_hash=file_hash,
                file_name=file_name,
                total_size=total_size,
                chunk_size=chunk_size,
                uploaded_chunks="[]",
                status="uploading",
            )
            session.add(task)
            await session.commit()
            return {
                "status": "created",
                "task_id": task_id,
                "uploaded_chunks": [],
            }

    async def receive_chunk(
        self,
        session: AsyncSession,
        *,
        user_id: int,
        task_id: str,
        chunk_index: int,
        upload: UploadFile,
    ) -> dict[str, Any]:
        async with self._lock_for(f"task:{task_id}"):
            task = await session.get(UploadTask, task_id)
            if task is None or task.user_id != user_id:
                raise UploadServiceError("upload task not found", 404)
            if task.status != "uploading":
                raise UploadServiceError(
                    f"task cannot receive chunks while status is {task.status}",
                    409,
                )

            expected_size = self._expected_chunk_size(task, chunk_index)
            task_dir = self.temp_dir / task.task_id
            await asyncio.to_thread(task_dir.mkdir, parents=True, exist_ok=True)
            target = task_dir / f"{chunk_index}.part"
            await asyncio.to_thread(
                self._receive_upload_to_file,
                upload.file,
                target,
                expected_size,
            )

            chunks = set(self._decode_chunks(task.uploaded_chunks))
            chunks.add(chunk_index)
            task.uploaded_chunks = json.dumps(sorted(chunks))
            await session.commit()
            return {
                "task_id": task.task_id,
                "chunk_index": chunk_index,
                "uploaded_chunks": sorted(chunks),
            }

    async def complete(
        self,
        session: AsyncSession,
        *,
        user_id: int,
        task_id: str,
    ) -> MediaItem:
        async with self._lock_for(f"task:{task_id}"):
            task = await session.get(UploadTask, task_id)
            if task is None or task.user_id != user_id:
                raise UploadServiceError("upload task not found", 404)

            existing = await self._find_media_by_hash(
                session, user_id, task.file_hash
            )
            if existing is not None:
                if task.status != "completed":
                    task.status = "completed"
                    await session.commit()
                return existing
            if task.status == "failed":
                raise UploadServiceError("task has failed; initialize a new task", 409)

            async with self._lock_for(f"hash:{user_id}:{task.file_hash}"):
                existing = await self._find_media_by_hash(
                    session, user_id, task.file_hash
                )
                if existing is not None:
                    task.status = "completed"
                    await session.commit()
                    return existing

                # Keep the simple server-side backstop: files already in the
                # upload pipeline may finish after another device reached the
                # free limit. Reject before expensive merge/process work.
                await self._ensure_trial_capacity(session)

                uploaded = self._present_chunks(task)
                expected = list(range(self._chunk_count(task)))
                missing = sorted(set(expected) - set(uploaded))
                if missing:
                    raise UploadServiceError(
                        f"missing chunks: {missing[:20]}"
                        + (" ..." if len(missing) > 20 else ""),
                        409,
                    )

                task.status = "merging"
                await session.commit()

                merged_path = (
                    self.temp_dir
                    / task.task_id
                    / f"merged_{self._safe_file_name(task.file_name)}"
                )
                merged_path.unlink(missing_ok=True)
                try:
                    digest, merged_size = await asyncio.to_thread(
                        self._merge_and_hash, task, merged_path
                    )
                except (OSError, UploadServiceError) as exc:
                    await self._mark_failed(session, task)
                    merged_path.unlink(missing_ok=True)
                    if isinstance(exc, UploadServiceError):
                        raise
                    raise UploadServiceError(
                        f"cannot merge chunks: {exc}", 500
                    ) from exc

                if merged_size != task.total_size or digest.lower() != task.file_hash:
                    await self._mark_failed(session, task)
                    merged_path.unlink(missing_ok=True)
                    raise UploadServiceError(
                        "merged file SHA256 does not match file_hash", 422
                    )

                await asyncio.to_thread(
                    self._apply_client_timestamp,
                    self.temp_dir / task.task_id / "metadata.json",
                    merged_path,
                )

                processed: ProcessedMedia | None = None
                try:
                    owner = await session.get(User, task.user_id)
                    if owner is None:
                        raise ValueError("upload owner no longer exists")
                    processed = await asyncio.to_thread(
                        self.processor.process,
                        merged_path,
                        task.file_hash,
                        owner.username,
                    )
                    folder_name = await resolve_target_folder(
                        session, task.user_id, processed.taken_at
                    )
                    relative_path = await asyncio.to_thread(
                        self._move_to_archive,
                        merged_path,
                        task.file_name,
                        task.file_hash,
                        folder_name,
                        owner.username,
                    )
                except (MediaProcessingError, OSError, ValueError) as exc:
                    if processed is not None:
                        await asyncio.to_thread(
                            self.processor.remove_user_thumbnail,
                            owner.username,
                            task.file_hash,
                            processed.taken_at,
                        )
                    await self._mark_failed(session, task)
                    raise UploadServiceError(str(exc), 422) from exc

                destination = self.pictures_dir / relative_path
                assert processed is not None
                try:
                    # Recheck immediately before the database insert so a task
                    # that spent a long time processing cannot create file
                    # 101 when another upload has filled the trial quota.
                    await self._ensure_trial_capacity(session)
                except TrialLimitReachedError:
                    destination.unlink(missing_ok=True)
                    await asyncio.to_thread(
                        self.processor.remove_user_thumbnail,
                        owner.username,
                        task.file_hash,
                        processed.taken_at,
                    )
                    task.status = "uploading"
                    await session.commit()
                    raise

                media = MediaItem(
                    user_id=task.user_id,
                    file_hash=task.file_hash,
                    file_name=task.file_name,
                    media_type=processed.media_type,
                    taken_at=processed.taken_at,
                    width=processed.width,
                    height=processed.height,
                    duration=processed.duration,
                    storage_type="mac_local",
                    disk_uuid=None,
                    relative_path=relative_path,
                    folder_name=folder_name,
                    thumb_path=processed.thumb_path,
                    file_size=destination.stat().st_size,
                    created_at=utc_now_naive(),
                )
                session.add(media)
                task.status = "completed"
                try:
                    await session.commit()
                except IntegrityError:
                    await session.rollback()
                    destination.unlink(missing_ok=True)
                    existing = await self._find_media_by_hash(
                        session, user_id, task.file_hash
                    )
                    if existing is None:
                        raise UploadServiceError(
                            "media record conflicted during commit", 409
                        )
                    return existing
                except Exception:
                    await session.rollback()
                    destination.unlink(missing_ok=True)
                    await asyncio.to_thread(
                        self.processor.remove_user_thumbnail,
                        owner.username,
                        task.file_hash,
                        processed.taken_at,
                    )
                    await self._mark_failed(session, task)
                    raise

                await asyncio.to_thread(
                    shutil.rmtree,
                    self.temp_dir / task.task_id,
                    True,
                )
                return media

    @staticmethod
    async def _ensure_trial_capacity(session: AsyncSession) -> None:
        license_status = await get_license_status(session)
        if (
            not license_status["is_pro"]
            and license_status["current_count"] >= TRIAL_LIMIT
        ):
            raise TrialLimitReachedError()

    async def _mark_failed(
        self, session: AsyncSession, task: UploadTask
    ) -> None:
        task.status = "failed"
        await session.commit()

    async def _find_media_by_hash(
        self,
        session: AsyncSession,
        user_id: int,
        file_hash: str,
    ) -> MediaItem | None:
        return await session.scalar(
            select(MediaItem)
            .where(
                MediaItem.user_id == user_id,
                MediaItem.file_hash == file_hash,
            )
            .limit(1)
        )

    def _present_chunks(self, task: UploadTask) -> list[int]:
        chunks = self._decode_chunks(task.uploaded_chunks)
        task_dir = self.temp_dir / task.task_id
        present: list[int] = []
        for index in sorted(set(chunks)):
            try:
                expected_size = self._expected_chunk_size(task, index)
            except UploadServiceError:
                continue
            part = task_dir / f"{index}.part"
            try:
                if part.is_file() and part.stat().st_size == expected_size:
                    present.append(index)
            except OSError:
                continue
        return present

    @staticmethod
    def _decode_chunks(serialized: str) -> list[int]:
        try:
            payload = json.loads(serialized)
        except (TypeError, json.JSONDecodeError):
            return []
        if not isinstance(payload, list):
            return []
        return sorted(
            {
                int(value)
                for value in payload
                if isinstance(value, int) and value >= 0
            }
        )

    @staticmethod
    def _chunk_count(task: UploadTask) -> int:
        return (task.total_size + task.chunk_size - 1) // task.chunk_size

    def _expected_chunk_size(self, task: UploadTask, chunk_index: int) -> int:
        chunk_count = self._chunk_count(task)
        if chunk_index < 0 or chunk_index >= chunk_count:
            raise UploadServiceError(
                f"chunk_index must be between 0 and {chunk_count - 1}", 422
            )
        if chunk_index == chunk_count - 1:
            return task.total_size - (chunk_count - 1) * task.chunk_size
        return task.chunk_size

    @staticmethod
    def _receive_upload_to_file(
        source: Any,
        target: Path,
        expected_size: int,
    ) -> None:
        temp_path = target.with_name(
            f".{target.name}.{uuid.uuid4().hex}.tmp"
        )
        total = 0
        try:
            source.seek(0)
            with temp_path.open("wb") as destination:
                while True:
                    block = source.read(_COPY_BUFFER_SIZE)
                    if not block:
                        break
                    total += len(block)
                    if total > expected_size:
                        raise UploadServiceError(
                            f"chunk is larger than expected size {expected_size}",
                            422,
                        )
                    destination.write(block)
                destination.flush()
                os.fsync(destination.fileno())
            if total != expected_size:
                raise UploadServiceError(
                    f"chunk size is {total}, expected {expected_size}",
                    422,
                )
            UploadCoordinator._replace_and_sync(temp_path, target)
        finally:
            temp_path.unlink(missing_ok=True)

    @staticmethod
    def _merge_and_hash(
        task: UploadTask, merged_path: Path
    ) -> tuple[str, int]:
        upload_dir = merged_path.parent
        digest = hashlib.sha256()
        total = 0
        temp_path = merged_path.with_name(f".{merged_path.name}.tmp")
        try:
            with temp_path.open("wb") as destination:
                for chunk_index in range(UploadCoordinator._chunk_count(task)):
                    part_path = upload_dir / f"{chunk_index}.part"
                    with part_path.open("rb") as source:
                        while True:
                            block = source.read(_COPY_BUFFER_SIZE)
                            if not block:
                                break
                            digest.update(block)
                            destination.write(block)
                            total += len(block)
                destination.flush()
                os.fsync(destination.fileno())
            merged_path.unlink(missing_ok=True)
            UploadCoordinator._replace_and_sync(temp_path, merged_path)
        finally:
            temp_path.unlink(missing_ok=True)
        return digest.hexdigest(), total

    def _move_to_archive(
        self,
        merged_path: Path,
        file_name: str,
        file_hash: str,
        folder_name: str,
        username: str,
    ) -> str:
        directory = self.pictures_dir / username / folder_name
        directory.mkdir(parents=True, exist_ok=True)
        safe_name = self._safe_file_name(file_name)
        destination = directory / safe_name
        if destination.exists():
            stem = destination.stem
            suffix = destination.suffix
            destination = directory / f"{stem}_{file_hash[:8]}{suffix}"
            counter = 2
            while destination.exists():
                destination = (
                    directory / f"{stem}_{file_hash[:8]}_{counter}{suffix}"
                )
                counter += 1
        self._replace_and_sync(merged_path, destination)
        return destination.relative_to(self.pictures_dir).as_posix()

    @staticmethod
    def _safe_file_name(file_name: str) -> str:
        name = Path(file_name).name.replace("\x00", "").strip()
        if name in {"", ".", ".."}:
            return "media"
        return _truncate_utf8(name, 200)

    @staticmethod
    def _replace_and_sync(source: Path, target: Path) -> None:
        os.replace(source, target)
        try:
            descriptor = os.open(target.parent, os.O_RDONLY)
        except OSError:
            return
        try:
            os.fsync(descriptor)
        except OSError:
            pass
        finally:
            os.close(descriptor)

    @staticmethod
    def _apply_client_timestamp(metadata_path: Path, target: Path) -> None:
        """Preserve the client timestamp for the processor's mtime fallback."""
        try:
            payload = json.loads(metadata_path.read_text(encoding="utf-8"))
            raw_taken_at = payload.get("taken_at")
            if not raw_taken_at:
                return
            timestamp = datetime.fromisoformat(str(raw_taken_at)).timestamp()
            os.utime(target, (timestamp, timestamp))
        except (OSError, TypeError, ValueError, json.JSONDecodeError):
            logger.warning("Could not apply client timestamp from %s", metadata_path)

    def _lock_for(self, key: str) -> asyncio.Lock:
        lock = self._locks.get(key)
        if lock is None:
            lock = asyncio.Lock()
            self._locks[key] = lock
        return lock


def _truncate_utf8(value: str, max_bytes: int) -> str:
    encoded = value.encode("utf-8")
    if len(encoded) <= max_bytes:
        return value
    return encoded[:max_bytes].decode("utf-8", errors="ignore")

