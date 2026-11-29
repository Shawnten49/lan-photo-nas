from __future__ import annotations

import asyncio
import ctypes
import json
import logging
import os
import sys
import tempfile
import uuid
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import psutil
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from .models import StorageDisk, utc_now_naive


logger = logging.getLogger(__name__)

DISK_METADATA_FILENAME = ".nas_disk_meta.json"
_SYSTEM_VOLUME_NAMES = {
    "recovery",
    "preboot",
    "vm",
    "system",
    "data",
}


class DiskManagerError(Exception):
    def __init__(self, message: str, status_code: int = 400) -> None:
        super().__init__(message)
        self.message = message
        self.status_code = status_code


@dataclass(frozen=True)
class DiskMetadata:
    disk_uuid: str
    disk_name: str
    format_version: int = 1

    def to_dict(self) -> dict[str, Any]:
        return {
            "disk_uuid": self.disk_uuid,
            "disk_name": self.disk_name,
            "format_version": self.format_version,
        }


@dataclass(frozen=True)
class ScannedVolume:
    volume_name: str
    mount_path: Path
    metadata: DiskMetadata | None


class DiskManager:
    """Discover and register external volumes using an on-disk marker file."""

    def __init__(
        self,
        volumes_root: Path | str | None = None,
        partitions_provider: Any | None = None,
    ) -> None:
        self.volumes_root = Path(
            volumes_root or ("/Volumes" if sys.platform == "darwin" else "")
        )
        self._partitions_provider = partitions_provider or psutil.disk_partitions

    def scan_volumes(self) -> list[ScannedVolume]:
        volumes: list[ScannedVolume] = []
        try:
            partitions = self._partitions_provider(all=False)
        except OSError as exc:
            logger.warning("Cannot enumerate disk partitions: %s", exc)
            return volumes

        seen_mounts: set[str] = set()
        for partition in partitions:
            mount_path = Path(partition.mountpoint)
            if not self._is_supported_external_partition(mount_path, partition):
                continue
            try:
                resolved = mount_path.resolve(strict=True)
                if not resolved.is_dir():
                    continue
            except OSError:
                continue
            mount_key = os.path.normcase(str(resolved))
            if mount_key in seen_mounts:
                continue
            seen_mounts.add(mount_key)

            metadata = self.read_metadata(resolved)
            volumes.append(
                ScannedVolume(
                    volume_name=self._volume_name(resolved),
                    mount_path=resolved,
                    metadata=metadata,
                )
            )
        return sorted(volumes, key=lambda volume: str(volume.mount_path).casefold())

    def read_metadata(self, mount_path: Path | str) -> DiskMetadata | None:
        metadata_path = Path(mount_path) / DISK_METADATA_FILENAME
        try:
            if metadata_path.stat().st_size > 64 * 1024:
                logger.warning("Ignoring oversized disk metadata: %s", metadata_path)
                return None
            payload = json.loads(metadata_path.read_text(encoding="utf-8"))
            disk_uuid = str(uuid.UUID(str(payload["disk_uuid"])))
            disk_name = str(payload["disk_name"]).strip()
            format_version = int(payload.get("format_version", 1))
        except FileNotFoundError:
            return None
        except (OSError, ValueError, KeyError, TypeError, json.JSONDecodeError) as exc:
            logger.warning("Ignoring invalid disk metadata %s: %s", metadata_path, exc)
            return None

        if not disk_name:
            return None
        return DiskMetadata(
            disk_uuid=disk_uuid,
            disk_name=disk_name,
            format_version=format_version,
        )

    async def register_disk(
        self,
        session: AsyncSession,
        mount_path: str,
        disk_name: str,
    ) -> StorageDisk:
        volume = self._validate_volume(mount_path)
        existing_metadata = await asyncio.to_thread(self.read_metadata, volume)

        # Re-registering a known disk preserves its UUID so media links stay valid.
        disk_uuid = (
            existing_metadata.disk_uuid
            if existing_metadata is not None
            else str(uuid.uuid4())
        )
        metadata = DiskMetadata(disk_uuid=disk_uuid, disk_name=disk_name)
        await asyncio.to_thread(self._write_metadata_atomic, volume, metadata)

        now = utc_now_naive()
        disk = await session.get(StorageDisk, disk_uuid)
        if disk is None:
            disk = StorageDisk(
                disk_uuid=disk_uuid,
                disk_name=disk_name,
                mount_path=str(volume),
                is_online=True,
                last_seen_at=now,
            )
            session.add(disk)
        else:
            disk.disk_name = disk_name
            disk.mount_path = str(volume)
            disk.is_online = True
            disk.last_seen_at = now

        await session.commit()
        await session.refresh(disk)
        return disk

    async def refresh_disks(self, session: AsyncSession) -> list[StorageDisk]:
        scanned = await asyncio.to_thread(self.scan_volumes)
        now = utc_now_naive()

        registered = (await session.scalars(select(StorageDisk))).all()
        disks_by_uuid = {disk.disk_uuid: disk for disk in registered}
        scanned_by_uuid: dict[str, ScannedVolume] = {}

        for volume in scanned:
            if volume.metadata is None:
                continue
            disk_uuid = volume.metadata.disk_uuid
            if disk_uuid in scanned_by_uuid:
                logger.warning(
                    "Disk UUID %s is mounted more than once; using %s",
                    disk_uuid,
                    scanned_by_uuid[disk_uuid].mount_path,
                )
                continue
            scanned_by_uuid[disk_uuid] = volume

        for disk_uuid, volume in scanned_by_uuid.items():
            assert volume.metadata is not None
            disk = disks_by_uuid.get(disk_uuid)
            if disk is None:
                disk = StorageDisk(
                    disk_uuid=disk_uuid,
                    disk_name=volume.metadata.disk_name,
                    mount_path=str(volume.mount_path),
                    is_online=True,
                    last_seen_at=now,
                )
                session.add(disk)
                disks_by_uuid[disk_uuid] = disk
            else:
                disk.mount_path = str(volume.mount_path)
                disk.is_online = True
                disk.last_seen_at = now

        for disk_uuid, disk in disks_by_uuid.items():
            if disk_uuid not in scanned_by_uuid:
                disk.is_online = False
                disk.mount_path = None

        await session.commit()
        return list(
            (
                await session.scalars(
                    select(StorageDisk).order_by(StorageDisk.disk_name)
                )
            ).all()
        )

    def _validate_volume(self, mount_path: str) -> Path:
        raw_path = Path(mount_path).expanduser()
        try:
            resolved = raw_path.resolve(strict=True)
        except OSError as exc:
            raise DiskManagerError(f"volume does not exist: {mount_path}") from exc

        if not resolved.is_dir() or self._is_system_volume(resolved):
            raise DiskManagerError("system volumes cannot be registered")

        valid_mounts: set[Path] = set()
        for partition in self._partitions_provider(all=False):
            partition_path = Path(partition.mountpoint)
            if not self._is_supported_external_partition(
                partition_path,
                partition,
            ):
                continue
            try:
                valid_mounts.add(partition_path.resolve(strict=True))
            except OSError:
                continue
        if resolved not in valid_mounts:
            raise DiskManagerError(
                "mount_path must be a mounted external or non-system drive"
            )
        if not resolved.is_dir():
            raise DiskManagerError("mount_path is not a directory")
        return resolved

    def _write_metadata_atomic(
        self, mount_path: Path, metadata: DiskMetadata
    ) -> None:
        target = mount_path / DISK_METADATA_FILENAME
        fd, temp_name = tempfile.mkstemp(
            prefix=f"{DISK_METADATA_FILENAME}.",
            suffix=".tmp",
            dir=mount_path,
        )
        temp_path = Path(temp_name)
        fd_owned = True
        try:
            if hasattr(os, "fchmod"):
                os.fchmod(fd, 0o600)
            handle = os.fdopen(fd, "w", encoding="utf-8")
            fd_owned = False
            with handle:
                json.dump(
                    metadata.to_dict(),
                    handle,
                    ensure_ascii=False,
                    indent=2,
                )
                handle.write("\n")
                handle.flush()
                os.fsync(handle.fileno())
            os.replace(temp_path, target)
            if sys.platform.startswith("win"):
                ctypes.windll.kernel32.SetFileAttributesW(str(target), 0x2)
        except (OSError, TypeError, ValueError) as exc:
            raise DiskManagerError(
                f"cannot write disk metadata to {mount_path}: {exc}"
            ) from exc
        finally:
            if fd_owned:
                os.close(fd)
            if temp_path.exists():
                temp_path.unlink(missing_ok=True)

    @staticmethod
    def _is_system_volume(volume: Path) -> bool:
        if sys.platform.startswith("win"):
            drive = volume.drive.upper()
            system_drive = os.getenv("SystemDrive", "C:").upper()
            return not drive or drive == system_drive

        name = volume.name.strip()
        normalized = name.casefold()
        if not name or name.startswith("."):
            return True
        if normalized.startswith("macintosh hd"):
            return True
        if normalized.startswith("com.apple.timemachine"):
            return True
        return normalized in _SYSTEM_VOLUME_NAMES

    def _is_supported_external_partition(
        self,
        mount_path: Path,
        partition: Any,
    ) -> bool:
        try:
            resolved = mount_path.resolve(strict=True)
        except OSError:
            return False
        if self._is_system_volume(resolved):
            return False

        options = str(getattr(partition, "opts", "")).casefold()
        if "cdrom" in options or "remote" in options:
            return False

        if sys.platform == "darwin":
            try:
                volumes_root = self.volumes_root.resolve(strict=True)
            except OSError:
                return False
            return resolved.parent == volumes_root

        if sys.platform.startswith("win"):
            drive = resolved.drive.upper()
            system_drive = os.getenv("SystemDrive", "C:").upper()
            return (
                len(drive) == 2
                and drive[1] == ":"
                and drive != system_drive
            )

        return "removable" in options

    @staticmethod
    def _volume_name(volume: Path) -> str:
        if sys.platform.startswith("win") and volume.drive:
            return volume.drive
        return volume.name or str(volume)

