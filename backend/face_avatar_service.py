from __future__ import annotations

import asyncio
import logging
import os
import tempfile
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from PIL import Image, ImageOps, UnidentifiedImageError
from sqlalchemy import func, select

from .config import FACE_AVATARS_DIR, PICTURES_DIR, THUMBNAILS_DIR
from .database import AsyncSessionLocal
from .models import MediaFace, MediaItem, StorageDisk


logger = logging.getLogger(__name__)

AVATAR_SIZE = 256
AVATAR_JPEG_QUALITY = 90
AVATAR_MARGIN_RATIO = 0.25
_BACKFILL_BATCH_SIZE = 100

try:
    from pillow_heif import register_heif_opener

    register_heif_opener()
except ImportError:
    pass


class FaceAvatarError(RuntimeError):
    """Raised when neither the original nor thumbnail can produce an avatar."""


@dataclass(frozen=True)
class AvatarGenerationResult:
    relative_path: str
    is_hd: bool
    source_path: Path


class FaceAvatarService:
    def __init__(
        self,
        *,
        pictures_dir: Path | str = PICTURES_DIR,
        thumbnails_dir: Path | str = THUMBNAILS_DIR,
        avatars_dir: Path | str = FACE_AVATARS_DIR,
    ) -> None:
        self.pictures_dir = Path(pictures_dir)
        self.thumbnails_dir = Path(thumbnails_dir)
        self.avatars_dir = Path(avatars_dir)

    def generate_for_face(
        self,
        media: MediaItem,
        face: MediaFace,
        disk: StorageDisk | None,
    ) -> AvatarGenerationResult:
        if face.id is None:
            raise FaceAvatarError("face must be flushed before generating avatar")

        original = self._original_path(media, disk)
        thumbnail = self._safe_path(
            self.thumbnails_dir,
            media.thumb_path,
        )
        if original is not None:
            try:
                return self._create_avatar(
                    source_path=original,
                    bbox=self._bbox(face),
                    user_id=media.user_id,
                    face_id=face.id,
                    is_hd=True,
                )
            except (FaceAvatarError, OSError, UnidentifiedImageError) as exc:
                logger.warning(
                    "HD avatar source failed for face %s (%s): %s; "
                    "using thumbnail fallback",
                    face.id,
                    original,
                    exc,
                )

        if thumbnail is None or not thumbnail.is_file():
            raise FaceAvatarError(
                f"no readable original or thumbnail for face {face.id}"
            )
        return self._create_avatar(
            source_path=thumbnail,
            bbox=self._bbox(face),
            user_id=media.user_id,
            face_id=face.id,
            is_hd=False,
        )

    def _create_avatar(
        self,
        *,
        source_path: Path,
        bbox: tuple[float, float, float, float],
        user_id: int,
        face_id: int,
        is_hd: bool,
    ) -> AvatarGenerationResult:
        if not source_path.is_file():
            raise FaceAvatarError(f"image does not exist: {source_path}")

        try:
            with Image.open(source_path) as source:
                image = ImageOps.exif_transpose(source).convert("RGB")
        except (OSError, UnidentifiedImageError, ValueError) as exc:
            raise FaceAvatarError(
                f"cannot decode image {source_path.name}: {exc}"
            ) from exc

        crop = self._square_crop_box(
            bbox,
            image_width=image.width,
            image_height=image.height,
        )
        avatar = image.crop(crop).resize(
            (AVATAR_SIZE, AVATAR_SIZE),
            Image.Resampling.LANCZOS,
        )

        relative = Path(str(user_id), f"{face_id}.jpg")
        target = self.avatars_dir / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        fd, temporary_name = tempfile.mkstemp(
            prefix=f".{face_id}.",
            suffix=".tmp",
            dir=target.parent,
        )
        os.close(fd)
        temporary = Path(temporary_name)
        try:
            avatar.save(
                temporary,
                format="JPEG",
                quality=AVATAR_JPEG_QUALITY,
                optimize=True,
            )
            os.replace(temporary, target)
        except (OSError, ValueError) as exc:
            raise FaceAvatarError(
                f"cannot save avatar for face {face_id}: {exc}"
            ) from exc
        finally:
            temporary.unlink(missing_ok=True)

        return AvatarGenerationResult(
            relative_path=relative.as_posix(),
            is_hd=is_hd,
            source_path=source_path,
        )

    def _original_path(
        self,
        media: MediaItem,
        disk: StorageDisk | None,
    ) -> Path | None:
        if media.storage_type == "mac_local":
            candidate = self._safe_path(
                self.pictures_dir,
                media.relative_path,
            )
        elif (
            media.storage_type == "external_disk"
            and disk is not None
            and disk.is_online
            and disk.mount_path
        ):
            candidate = self._safe_path(
                Path(disk.mount_path),
                media.relative_path,
            )
        else:
            return None
        return candidate if candidate is not None and candidate.is_file() else None

    @staticmethod
    def _safe_path(root: Path, relative_path: str) -> Path | None:
        relative = Path(relative_path)
        if relative.is_absolute() or ".." in relative.parts:
            return None
        try:
            root_resolved = root.resolve()
            candidate = (root_resolved / relative).resolve()
            candidate.relative_to(root_resolved)
        except (OSError, ValueError):
            return None
        return candidate

    @staticmethod
    def _bbox(face: MediaFace) -> tuple[float, float, float, float]:
        x1, x2 = sorted((face.bbox_x1, face.bbox_x2))
        y1, y2 = sorted((face.bbox_y1, face.bbox_y2))
        return (
            max(0.0, min(1.0, x1)),
            max(0.0, min(1.0, y1)),
            max(0.0, min(1.0, x2)),
            max(0.0, min(1.0, y2)),
        )

    @staticmethod
    def _square_crop_box(
        bbox: tuple[float, float, float, float],
        *,
        image_width: int,
        image_height: int,
    ) -> tuple[int, int, int, int]:
        x1, y1, x2, y2 = bbox
        center_x = (x1 + x2) * image_width / 2
        center_y = (y1 + y2) * image_height / 2
        face_width = max(1.0, (x2 - x1) * image_width)
        face_height = max(1.0, (y2 - y1) * image_height)

        # 25% margin on every side, while never exceeding the source bounds.
        crop_side = max(face_width, face_height) * (
            1 + AVATAR_MARGIN_RATIO * 2
        )
        crop_side = min(crop_side, float(image_width), float(image_height))
        crop_side = max(1.0, crop_side)
        left = center_x - crop_side / 2
        top = center_y - crop_side / 2
        left = min(max(0.0, left), image_width - crop_side)
        top = min(max(0.0, top), image_height - crop_side)
        right = min(float(image_width), left + crop_side)
        bottom = min(float(image_height), top + crop_side)
        return (
            round(left),
            round(top),
            max(round(left) + 1, round(right)),
            max(round(top) + 1, round(bottom)),
        )


async def backfill_hd_avatars(
    *,
    service: FaceAvatarService | None = None,
    batch_size: int = _BACKFILL_BATCH_SIZE,
) -> dict[str, Any]:
    """Generate avatars for every media_face currently marked non-HD."""
    avatar_service = service or FaceAvatarService()
    result: dict[str, Any] = {
        "total_items": 0,
        "processed_items": 0,
        "hd_items": 0,
        "fallback_items": 0,
        "failed_items": 0,
        "errors": [],
    }

    async with AsyncSessionLocal() as session:
        max_face_id = await session.scalar(
            select(func.max(MediaFace.id)).where(
                MediaFace.is_hd_avatar.is_(False)
            )
        )
        if max_face_id is None:
            return result
        result["total_items"] = int(
            (
                await session.scalar(
                    select(func.count())
                    .select_from(MediaFace)
                    .where(
                        MediaFace.is_hd_avatar.is_(False),
                        MediaFace.id <= max_face_id,
                    )
                )
            )
            or 0
        )

    last_face_id = 0
    while last_face_id < int(max_face_id):
        async with AsyncSessionLocal() as session:
            face_ids = (
                await session.scalars(
                    select(MediaFace.id)
                    .where(
                        MediaFace.is_hd_avatar.is_(False),
                        MediaFace.id > last_face_id,
                        MediaFace.id <= max_face_id,
                    )
                    .order_by(MediaFace.id)
                    .limit(max(1, batch_size))
                )
            ).all()
            if not face_ids:
                break

            for face_id in face_ids:
                last_face_id = face_id
                row = (
                    await session.execute(
                        select(MediaFace, MediaItem, StorageDisk)
                        .join(MediaItem, MediaItem.id == MediaFace.media_id)
                        .outerjoin(
                            StorageDisk,
                            StorageDisk.disk_uuid == MediaItem.disk_uuid,
                        )
                        .where(MediaFace.id == face_id)
                    )
                ).first()
                if row is None:
                    result["failed_items"] += 1
                    continue
                face, media, disk = row
                try:
                    generated = await asyncio.to_thread(
                        avatar_service.generate_for_face,
                        media,
                        face,
                        disk,
                    )
                    face.avatar_path = generated.relative_path
                    face.is_hd_avatar = generated.is_hd
                    await session.commit()
                    result["processed_items"] += 1
                    if generated.is_hd:
                        result["hd_items"] += 1
                    else:
                        result["fallback_items"] += 1
                except Exception as exc:
                    await session.rollback()
                    result["failed_items"] += 1
                    if len(result["errors"]) < 50:
                        result["errors"].append(
                            f"face {face_id}: {exc}"
                        )
                    logger.warning(
                        "Avatar backfill failed for face %s: %s",
                        face_id,
                        exc,
                    )
    return result
