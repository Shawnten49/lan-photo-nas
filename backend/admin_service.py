from __future__ import annotations

import asyncio
import hashlib
import itertools
import json
import logging
import os
import uuid
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any, Iterator, Optional

from sqlalchemy import select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from .archive_service import resolve_target_folder
from .config import PICTURES_DIR
from .database import AsyncSessionLocal
from .disk_manager import DiskManager, DISK_METADATA_FILENAME
from .media_processor import (
    IMAGE_EXTENSIONS,
    VIDEO_EXTENSIONS,
    MediaProcessingError,
    MediaProcessor,
)
from .models import AdminJob, MediaItem, StorageDisk, User, utc_now_naive


logger = logging.getLogger(__name__)

_COPY_BUFFER_SIZE = 1024 * 1024
_BATCH_SIZE = 100
_MAX_ERRORS_IN_RESULT = 100
_MEDIA_EXTENSIONS = IMAGE_EXTENSIONS | VIDEO_EXTENSIONS
_RESTRICTED_MAC_ROOTS = {
    Path("/System"),
    Path("/Library"),
    Path("/usr"),
    Path("/bin"),
    Path("/sbin"),
    Path("/Applications"),
}


class AdminServiceError(Exception):
    def __init__(self, message: str, status_code: int = 400) -> None:
        super().__init__(message)
        self.message = message
        self.status_code = status_code


@dataclass(frozen=True)
class ScanContext:
    scan_root: Path
    storage_root: Path
    storage_type: str
    disk_uuid: Optional[str]
    user_id: int


class AdminJobService:
    def __init__(
        self,
        processor: MediaProcessor,
        disk_manager: DiskManager,
    ) -> None:
        self.processor = processor
        self.disk_manager = disk_manager
        self._tasks: dict[str, asyncio.Task[None]] = {}

    async def create_scan_job(
        self,
        session: AsyncSession,
        *,
        path: str,
        user_id: int,
    ) -> AdminJob:
        await self._require_user(session, user_id)
        context = await self._resolve_scan_context(session, path, user_id)
        job = AdminJob(
            job_id=str(uuid.uuid4()),
            job_type="scan_legacy",
            status="queued",
            total_items=0,
            processed_items=0,
            succeeded_items=0,
            failed_items=0,
        )
        session.add(job)
        await session.commit()
        await session.refresh(job)
        self._schedule(job.job_id, self._run_scan(job.job_id, context))
        return job

    async def create_migration_job(
        self,
        session: AsyncSession,
        *,
        disk_uuid: str,
        media_ids: Optional[list[int]],
        year: Optional[int],
        month: Optional[int],
        folder_name: Optional[str],
        user_id: Optional[int],
    ) -> AdminJob:
        disk = await self._require_online_disk(session, disk_uuid)
        await self._validate_disk_marker(disk)
        selected_ids = await self._select_migration_ids(
            session,
            media_ids=media_ids,
            year=year,
            month=month,
            folder_name=folder_name,
            user_id=user_id,
        )

        job = AdminJob(
            job_id=str(uuid.uuid4()),
            job_type="migrate_to_disk",
            status="queued",
            total_items=len(selected_ids),
            processed_items=0,
            succeeded_items=0,
            failed_items=0,
        )
        session.add(job)
        await session.commit()
        await session.refresh(job)
        self._schedule(
            job.job_id,
            self._run_migration(
                job.job_id,
                disk_uuid=disk_uuid,
                media_ids=selected_ids,
                user_id=user_id,
            ),
        )
        return job

    async def get_job(
        self, session: AsyncSession, job_id: str
    ) -> AdminJob | None:
        return await session.get(AdminJob, job_id)

    async def fail_interrupted_jobs(self) -> None:
        """Jobs cannot survive a process restart; expose that state honestly."""
        async with AsyncSessionLocal() as session:
            await session.execute(
                update(AdminJob)
                .where(AdminJob.status.in_(("queued", "running")))
                .values(
                    status="failed",
                    error_message="server restarted before the job completed",
                    finished_at=utc_now_naive(),
                )
            )
            await session.commit()

    async def shutdown(self) -> None:
        tasks = list(self._tasks.values())
        for task in tasks:
            task.cancel()
        if tasks:
            await asyncio.gather(*tasks, return_exceptions=True)

    async def _run_scan(self, job_id: str, context: ScanContext) -> None:
        async with AsyncSessionLocal() as session:
            job = await session.get(AdminJob, job_id)
            if job is None:
                return
            job.status = "running"
            job.started_at = utc_now_naive()
            await session.commit()

            result: dict[str, Any] = {
                "scan_root": str(context.scan_root),
                "storage_type": context.storage_type,
                "disk_uuid": context.disk_uuid,
                "duplicates": 0,
                "errors": [],
            }
            try:
                file_iterator = self._iter_media_files(context.scan_root)
                while True:
                    batch = await asyncio.to_thread(
                        self._next_file_batch, file_iterator, _BATCH_SIZE
                    )
                    if not batch:
                        break
                    for path in batch:
                        job.total_items += 1
                        job.current_path = str(path)
                        try:
                            created = await self._scan_one(session, path, context)
                            if created:
                                job.succeeded_items += 1
                            else:
                                result["duplicates"] += 1
                        except (MediaProcessingError, OSError, ValueError) as exc:
                            await session.rollback()
                            job = await session.get(AdminJob, job_id)
                            if job is None:
                                return
                            job.failed_items += 1
                            self._append_error(result, path, exc)
                            logger.warning("Legacy scan failed for %s: %s", path, exc)
                        except IntegrityError:
                            await session.rollback()
                            job = await session.get(AdminJob, job_id)
                            if job is None:
                                return
                            result["duplicates"] += 1
                        finally:
                            job.processed_items += 1
                            job.result_json = json.dumps(
                                result, ensure_ascii=False
                            )
                            await session.commit()

                await self._finish_job(session, job, result)
            except asyncio.CancelledError:
                await self._cancel_job(session, job_id)
                raise
            except Exception as exc:
                logger.exception("Legacy scan job %s failed", job_id)
                await session.rollback()
                job = await session.get(AdminJob, job_id)
                if job is not None:
                    job.status = "failed"
                    job.error_message = str(exc)
                    job.finished_at = utc_now_naive()
                    await session.commit()

    async def _run_migration(
        self,
        job_id: str,
        *,
        disk_uuid: str,
        media_ids: list[int],
        user_id: Optional[int],
    ) -> None:
        async with AsyncSessionLocal() as session:
            job = await session.get(AdminJob, job_id)
            if job is None:
                return
            job.status = "running"
            job.started_at = utc_now_naive()
            await session.commit()

            result: dict[str, Any] = {
                "disk_uuid": disk_uuid,
                "user_id": user_id,
                "migrated_media_ids": [],
                "skipped_media_ids": [],
                "cleanup_warnings": [],
                "errors": [],
            }
            try:
                disk = await self._require_online_disk(session, disk_uuid)
                await self._validate_disk_marker(disk)
                disk_root = Path(disk.mount_path or "")

                for media_id in media_ids:
                    job.current_path = f"media_id={media_id}"
                    media = await session.get(MediaItem, media_id)
                    if (
                        media is None
                        or media.storage_type != "mac_local"
                        or (
                            user_id is not None
                            and media.user_id != user_id
                        )
                    ):
                        result["skipped_media_ids"].append(media_id)
                        job.processed_items += 1
                        job.succeeded_items += 1
                        await session.commit()
                        continue

                    try:
                        source_relative_path = media.relative_path
                        owner = await session.get(User, media.user_id)
                        if owner is None:
                            raise ValueError("media owner no longer exists")
                        relative_path = await self._migrate_one(
                            disk_root,
                            media,
                            job_id,
                            owner.username,
                        )
                        media.storage_type = "external_disk"
                        media.disk_uuid = disk_uuid
                        media.relative_path = relative_path
                        try:
                            await session.commit()
                        except Exception:
                            await session.rollback()
                            destination = self._safe_join(
                                disk_root, relative_path
                            )
                            destination.unlink(missing_ok=True)
                            raise
                        result["migrated_media_ids"].append(media_id)
                        job.succeeded_items += 1
                        cleaned = await self._delete_mac_source(
                            source_relative_path
                        )
                        if not cleaned:
                            result["cleanup_warnings"].append(media_id)
                    except asyncio.CancelledError:
                        raise
                    except Exception as exc:
                        await session.rollback()
                        job = await session.get(AdminJob, job_id)
                        if job is None:
                            return
                        job.failed_items += 1
                        self._append_error(result, f"media_id={media_id}", exc)
                        logger.warning(
                            "Migration failed for media %s: %s", media_id, exc
                        )
                    finally:
                        job.processed_items += 1
                        job.result_json = json.dumps(
                            result, ensure_ascii=False
                        )
                        await session.commit()

                await self._finish_job(session, job, result)
            except asyncio.CancelledError:
                await self._cancel_job(session, job_id)
                raise
            except Exception as exc:
                logger.exception("Migration job %s failed", job_id)
                await session.rollback()
                job = await session.get(AdminJob, job_id)
                if job is not None:
                    job.status = "failed"
                    job.error_message = str(exc)
                    job.finished_at = utc_now_naive()
                    await session.commit()

    async def _scan_one(
        self,
        session: AsyncSession,
        path: Path,
        context: ScanContext,
    ) -> bool:
        owner = await session.get(User, context.user_id)
        if owner is None:
            raise ValueError("scan owner no longer exists")
        file_hash = await asyncio.to_thread(self._sha256_file, path)
        existing = await session.scalar(
            select(MediaItem)
            .where(
                MediaItem.user_id == context.user_id,
                MediaItem.file_hash == file_hash,
            )
            .limit(1)
        )
        if existing is not None:
            return False

        processed = await asyncio.to_thread(
            self.processor.process,
            path,
            file_hash,
            owner.username,
        )
        folder_name = await resolve_target_folder(
            session, context.user_id, processed.taken_at
        )
        link_created: Optional[Path] = None
        try:
            if context.storage_type == "external_disk":
                relative_path = path.relative_to(context.storage_root).as_posix()
                storage_type = "external_disk"
                disk_uuid = context.disk_uuid
            else:
                relative_path, link_created = await asyncio.to_thread(
                    self._legacy_link_relative_path,
                    path,
                    file_hash,
                    folder_name,
                    owner.username,
                )
                storage_type = "mac_local"
                disk_uuid = None

            media = MediaItem(
                user_id=context.user_id,
                file_hash=file_hash,
                file_name=path.name,
                media_type=processed.media_type,
                taken_at=processed.taken_at,
                width=processed.width,
                height=processed.height,
                duration=processed.duration,
                storage_type=storage_type,
                disk_uuid=disk_uuid,
                relative_path=relative_path,
                folder_name=folder_name,
                thumb_path=processed.thumb_path,
                file_size=path.stat().st_size,
                created_at=utc_now_naive(),
            )
            session.add(media)
            await session.commit()
            return True
        except IntegrityError:
            await session.rollback()
            existing = await session.scalar(
                select(MediaItem)
                .where(
                    MediaItem.user_id == context.user_id,
                    MediaItem.file_hash == file_hash,
                )
                .limit(1)
            )
            if link_created is not None:
                link_created.unlink(missing_ok=True)
            if existing is not None:
                return False
            await asyncio.to_thread(
                self.processor.remove_user_thumbnail,
                owner.username,
                file_hash,
                processed.taken_at,
            )
            raise
        except Exception:
            await session.rollback()
            if link_created is not None:
                link_created.unlink(missing_ok=True)
            existing = await session.scalar(
                select(MediaItem)
                .where(
                    MediaItem.user_id == context.user_id,
                    MediaItem.file_hash == file_hash,
                )
                .limit(1)
            )
            if existing is None:
                await asyncio.to_thread(
                    self.processor.remove_user_thumbnail,
                    owner.username,
                    file_hash,
                    processed.taken_at,
                )
            raise

    async def _migrate_one(
        self,
        disk_root: Path,
        media: MediaItem,
        job_id: str,
        username: str,
    ) -> str:
        if media.disk_uuid is not None:
            raise ValueError("media already references an external disk")
        source = self._safe_join(PICTURES_DIR, media.relative_path)
        if not source.is_file():
            raise ValueError(
                f"电脑本地源文件不存在：{media.relative_path}"
            )

        destination_relative = self._migration_relative_path(
            disk_root,
            media,
            username,
        )
        destination = self._safe_join(disk_root, destination_relative)
        destination.parent.mkdir(parents=True, exist_ok=True)
        temporary = destination.with_name(
            f".{destination.name}.{job_id}.migrating"
        )
        temporary.unlink(missing_ok=True)
        try:
            copied_hash = await asyncio.to_thread(
                self._copy_and_hash, source, temporary
            )
            if copied_hash.lower() != media.file_hash.lower():
                raise ValueError("source SHA256 differs from media_items.file_hash")
            self._replace_and_sync(temporary, destination)
            target_hash = await asyncio.to_thread(self._sha256_file, destination)
            if target_hash.lower() != media.file_hash.lower():
                destination.unlink(missing_ok=True)
                raise ValueError("target SHA256 verification failed")
            return destination_relative
        finally:
            temporary.unlink(missing_ok=True)

    @staticmethod
    async def _delete_mac_source(relative_path: str) -> bool:
        source = AdminJobService._safe_join(PICTURES_DIR, relative_path)
        success = True
        try:
            try:
                link_target = (
                    source.resolve(strict=True) if source.is_symlink() else None
                )
            except FileNotFoundError:
                link_target = None
            await asyncio.to_thread(source.unlink, missing_ok=True)
            if (
                link_target is not None
                and not _is_relative_to(link_target, PICTURES_DIR.resolve())
                and link_target.is_file()
            ):
                await asyncio.to_thread(link_target.unlink, missing_ok=True)
        except OSError:
            success = False
            logger.exception(
                "Media migrated, but local source could not be removed: %s", source
            )
        return success

    async def _resolve_scan_context(
        self,
        session: AsyncSession,
        path: str,
        user_id: int,
    ) -> ScanContext:
        raw_path = Path(path).expanduser()
        try:
            resolved = raw_path.resolve(strict=True)
        except OSError as exc:
            raise AdminServiceError(f"path does not exist: {path}", 404) from exc
        if not resolved.is_dir():
            raise AdminServiceError("scan path must be a directory", 422)
        if resolved == Path("/"):
            raise AdminServiceError("cannot scan the filesystem root", 422)

        volumes = await asyncio.to_thread(self.disk_manager.scan_volumes)
        matched_volume = None
        volumes_root = self.disk_manager.volumes_root.resolve()
        for volume in volumes:
            volume_root = volume.mount_path.resolve()
            if _is_relative_to(resolved, volume_root):
                matched_volume = volume
                break

        if matched_volume is not None:
            if matched_volume.metadata is None:
                raise AdminServiceError(
                    "external disk is not registered; register it first", 409
                )
            await self.disk_manager.refresh_disks(session)
            disk = await session.get(
                StorageDisk, matched_volume.metadata.disk_uuid
            )
            if disk is None or not disk.is_online or not disk.mount_path:
                raise AdminServiceError("external disk is offline", 409)
            return ScanContext(
                scan_root=resolved,
                storage_root=Path(disk.mount_path).resolve(),
                storage_type="external_disk",
                disk_uuid=disk.disk_uuid,
                user_id=user_id,
            )

        if _is_relative_to(resolved, volumes_root):
            raise AdminServiceError(
                "path must be inside a registered /Volumes disk", 409
            )
        for restricted in _RESTRICTED_MAC_ROOTS:
            if _is_relative_to(resolved, restricted):
                raise AdminServiceError(
                    f"scanning protected system path is not allowed: {restricted}",
                    403,
                )

        return ScanContext(
            scan_root=resolved,
            storage_root=PICTURES_DIR.resolve(),
            storage_type="mac_local",
            disk_uuid=None,
            user_id=user_id,
        )

    @staticmethod
    async def _require_user(session: AsyncSession, user_id: int) -> User:
        user = await session.get(User, user_id)
        if user is None:
            raise AdminServiceError("user not found", 404)
        return user

    @staticmethod
    async def _require_online_disk(
        session: AsyncSession, disk_uuid: str
    ) -> StorageDisk:
        disk = await session.get(StorageDisk, disk_uuid)
        if disk is None:
            raise AdminServiceError("disk not found", 404)
        if not disk.is_online or not disk.mount_path:
            raise AdminServiceError("target disk is offline", 409)
        return disk

    async def _validate_disk_marker(self, disk: StorageDisk) -> None:
        if not disk.mount_path:
            raise AdminServiceError("target disk is offline", 409)
        metadata = await asyncio.to_thread(
            self.disk_manager.read_metadata, disk.mount_path
        )
        if metadata is None or metadata.disk_uuid != disk.disk_uuid:
            raise AdminServiceError(
                (
                    f"mounted disk does not contain matching "
                    f"{DISK_METADATA_FILENAME}"
                ),
                409,
            )

    @staticmethod
    async def _select_migration_ids(
        session: AsyncSession,
        *,
        media_ids: Optional[list[int]],
        year: Optional[int],
        month: Optional[int],
        folder_name: Optional[str],
        user_id: Optional[int],
    ) -> list[int]:
        query = select(MediaItem.id).where(MediaItem.storage_type == "mac_local")
        if user_id is not None:
            query = query.where(MediaItem.user_id == user_id)
        if media_ids is not None:
            query = query.where(MediaItem.id.in_(media_ids))
        elif folder_name is not None:
            query = query.where(MediaItem.folder_name == folder_name)
        else:
            assert year is not None
            start = datetime(year, month or 1, 1)
            if month is None:
                end = datetime(year + 1, 1, 1)
            elif month == 12:
                end = datetime(year + 1, 1, 1)
            else:
                end = datetime(year, month + 1, 1)
            query = query.where(
                MediaItem.taken_at >= start,
                MediaItem.taken_at < end,
            )
        return list((await session.scalars(query.order_by(MediaItem.id))).all())

    def _schedule(self, job_id: str, coroutine: Any) -> None:
        task = asyncio.create_task(
            coroutine,
            name=f"admin-job-{job_id}",
        )
        self._tasks[job_id] = task
        task.add_done_callback(lambda _: self._tasks.pop(job_id, None))

    async def _finish_job(
        self,
        session: AsyncSession,
        job: AdminJob,
        result: dict[str, Any],
    ) -> None:
        job.status = (
            "completed" if job.failed_items == 0 else "completed_with_errors"
        )
        job.current_path = None
        job.finished_at = utc_now_naive()
        job.result_json = json.dumps(result, ensure_ascii=False)
        await session.commit()

    async def _cancel_job(self, session: AsyncSession, job_id: str) -> None:
        await session.rollback()
        job = await session.get(AdminJob, job_id)
        if job is not None:
            job.status = "cancelled"
            job.error_message = "server shutdown cancelled the job"
            job.finished_at = utc_now_naive()
            await session.commit()

    @staticmethod
    def _append_error(
        result: dict[str, Any],
        path: Path | str,
        error: Exception,
    ) -> None:
        errors = result["errors"]
        if len(errors) < _MAX_ERRORS_IN_RESULT:
            errors.append({"path": str(path), "error": str(error)})

    @staticmethod
    def _iter_media_files(root: Path) -> Iterator[Path]:
        for directory, directory_names, file_names in os.walk(
            root, followlinks=False
        ):
            directory_names[:] = sorted(
                name
                for name in directory_names
                if not name.startswith(".")
                and name not in {"@eaDir", "__MACOSX"}
            )
            for file_name in sorted(file_names):
                if file_name.startswith("._"):
                    continue
                if Path(file_name).suffix.casefold() not in _MEDIA_EXTENSIONS:
                    continue
                candidate = Path(directory) / file_name
                try:
                    if candidate.is_file():
                        yield candidate
                except OSError:
                    continue

    @staticmethod
    def _next_file_batch(
        iterator: Iterator[Path], batch_size: int
    ) -> list[Path]:
        return list(itertools.islice(iterator, batch_size))

    @staticmethod
    def _sha256_file(path: Path) -> str:
        digest = hashlib.sha256()
        with path.open("rb") as handle:
            while True:
                block = handle.read(_COPY_BUFFER_SIZE)
                if not block:
                    break
                digest.update(block)
        return digest.hexdigest()

    @staticmethod
    def _copy_and_hash(source: Path, target: Path) -> str:
        digest = hashlib.sha256()
        with source.open("rb") as src, target.open("wb") as dst:
            while True:
                block = src.read(_COPY_BUFFER_SIZE)
                if not block:
                    break
                digest.update(block)
                dst.write(block)
            dst.flush()
            os.fsync(dst.fileno())
        return digest.hexdigest()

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

    def _legacy_link_relative_path(
        self,
        source: Path,
        file_hash: str,
        folder_name: str,
        username: str,
    ) -> tuple[str, Optional[Path]]:
        pictures_root = PICTURES_DIR.resolve()
        if _is_relative_to(source, pictures_root):
            return source.relative_to(pictures_root).as_posix(), None

        relative = Path(
            username,
            folder_name,
            f"{file_hash}{source.suffix.casefold()}",
        )
        link_path = pictures_root / relative
        link_path.parent.mkdir(parents=True, exist_ok=True)
        if link_path.is_symlink() or link_path.exists():
            if link_path.is_symlink() and link_path.resolve() == source.resolve():
                return relative.as_posix(), None
            raise ValueError(f"legacy catalog path collision: {relative}")
        os.symlink(source, link_path)
        return relative.as_posix(), link_path

    @staticmethod
    def _migration_relative_path(
        disk_root: Path,
        media: MediaItem,
        username: str,
    ) -> str:
        if Path(media.folder_name).name != media.folder_name:
            raise ValueError(f"unsafe folder name: {media.folder_name}")
        if Path(username).name != username:
            raise ValueError(f"unsafe username: {username}")
        directory = Path(username, media.folder_name)
        safe_name = _safe_file_name(media.file_name)
        relative = directory / safe_name
        counter = 1
        while (disk_root / relative).exists():
            relative = directory / (
                f"{Path(safe_name).stem}_{media.file_hash[:8]}"
                f"{Path(safe_name).suffix}"
            )
            counter += 1
            if counter > 2:
                relative = directory / (
                    f"{Path(safe_name).stem}_{media.file_hash[:8]}_{counter}"
                    f"{Path(safe_name).suffix}"
                )
        return relative.as_posix()

    @staticmethod
    def _safe_join(root: Path, relative_path: str) -> Path:
        relative = Path(relative_path)
        if relative.is_absolute() or ".." in relative.parts:
            raise ValueError(f"unsafe relative path: {relative_path}")
        root_absolute = root.absolute()
        candidate = root_absolute / relative
        normalized = Path(os.path.normpath(candidate))
        if not _is_relative_to(normalized, root_absolute):
            raise ValueError(f"unsafe relative path: {relative_path}")
        return normalized


def _safe_file_name(file_name: str) -> str:
    name = Path(file_name).name.replace("\x00", "").strip()
    if name in {"", ".", ".."}:
        return "media"
    return _truncate_utf8(name, 200)


def _truncate_utf8(value: str, max_bytes: int) -> str:
    encoded = value.encode("utf-8")
    if len(encoded) <= max_bytes:
        return value
    return encoded[:max_bytes].decode("utf-8", errors="ignore")


def _is_relative_to(path: Path, root: Path) -> bool:
    try:
        path.relative_to(root)
        return True
    except ValueError:
        return False

