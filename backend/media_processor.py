from __future__ import annotations

import json
import logging
import re
import subprocess
import uuid
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any

from PIL import Image, ImageOps, UnidentifiedImageError

from .config import FFMPEG_BIN, FFPROBE_BIN, THUMBNAILS_DIR


logger = logging.getLogger(__name__)

try:
    from pillow_heif import register_heif_opener

    register_heif_opener()
    HEIF_SUPPORTED = True
except ImportError:
    HEIF_SUPPORTED = False


IMAGE_EXTENSIONS = {
    ".jpg",
    ".jpeg",
    ".png",
    ".heic",
    ".heif",
    ".webp",
    ".gif",
    ".tif",
    ".tiff",
    ".bmp",
}
VIDEO_EXTENSIONS = {
    ".mp4",
    ".mov",
    ".m4v",
    ".avi",
    ".mkv",
    ".webm",
}

_DATE_PATTERN = re.compile(
    r"(?<!\d)"
    r"(?P<year>(?:19|20)\d{2})[-_.]?"
    r"(?P<month>0[1-9]|1[0-2])[-_.]?"
    r"(?P<day>0[1-9]|[12]\d|3[01])"
    r"(?:[T _-]?"
    r"(?P<hour>[01]\d|2[0-3])[-_.:]?"
    r"(?P<minute>[0-5]\d)"
    r"(?:[-_.:]?(?P<second>[0-5]\d)(?P<fraction>\d{1,9})?)?"
    r")?"
    r"(?!\d)"
)


class MediaProcessingError(Exception):
    pass


@dataclass(frozen=True)
class ProcessedMedia:
    media_type: str
    taken_at: datetime
    width: int
    height: int
    duration: float
    thumb_path: str
    thumb_absolute_path: Path


@dataclass(frozen=True)
class VideoMetadata:
    duration: float
    width: int
    height: int
    embedded_taken_at: datetime | None


class MediaProcessor:
    def __init__(self, thumbnails_dir: Path | str = THUMBNAILS_DIR) -> None:
        self.thumbnails_dir = Path(thumbnails_dir)

    def process(
        self,
        source_path: Path | str,
        file_hash: str,
        username: str,
    ) -> ProcessedMedia:
        path = Path(source_path)
        media_type = self.detect_media_type(path.name)
        self._validate_username(username)
        if not re.fullmatch(r"[a-fA-F0-9]{64}", file_hash):
            raise MediaProcessingError("file_hash must be a SHA256 value")
        normalized_hash = file_hash.lower()
        try:
            if media_type == "image":
                result = self._process_image(
                    path,
                    normalized_hash,
                    username,
                )
            else:
                result = self._process_video(
                    path,
                    normalized_hash,
                    username,
                )
        except MediaProcessingError:
            raise
        except (OSError, UnidentifiedImageError, ValueError, subprocess.SubprocessError) as exc:
            raise MediaProcessingError(
                f"failed to process {path.name}: {exc}"
            ) from exc
        return result

    @staticmethod
    def detect_media_type(file_name: str) -> str:
        extension = Path(file_name).suffix.casefold()
        if extension in IMAGE_EXTENSIONS:
            return "image"
        if extension in VIDEO_EXTENSIONS:
            return "video"
        raise MediaProcessingError(
            f"unsupported media extension: {extension or '(none)'}"
        )

    def _process_image(
        self,
        path: Path,
        file_hash: str,
        username: str,
    ) -> ProcessedMedia:
        try:
            with Image.open(path) as source:
                embedded_taken_at = self._read_exif_taken_at(source)
                image = ImageOps.exif_transpose(source)
                width, height = image.size
                taken_at = self._resolve_taken_at(
                    path, embedded_taken_at=embedded_taken_at
                )
                thumb_relative, thumb_path = self._thumbnail_target(
                    username,
                    file_hash,
                    taken_at,
                )
                self._write_pillow_webp(image, thumb_path)
        except UnidentifiedImageError as exc:
            raise MediaProcessingError(f"invalid image: {path.name}") from exc

        return ProcessedMedia(
            media_type="image",
            taken_at=taken_at,
            width=width,
            height=height,
            duration=0.0,
            thumb_path=thumb_relative,
            thumb_absolute_path=thumb_path,
        )

    def _process_video(
        self,
        path: Path,
        file_hash: str,
        username: str,
    ) -> ProcessedMedia:
        metadata = self._probe_video(path)
        taken_at = self._resolve_taken_at(
            path, embedded_taken_at=metadata.embedded_taken_at
        )
        thumb_relative, thumb_path = self._thumbnail_target(
            username,
            file_hash,
            taken_at,
        )
        self._write_video_webp(path, thumb_path)
        return ProcessedMedia(
            media_type="video",
            taken_at=taken_at,
            width=metadata.width,
            height=metadata.height,
            duration=metadata.duration,
            thumb_path=thumb_relative,
            thumb_absolute_path=thumb_path,
        )

    def _read_exif_taken_at(self, image: Image.Image) -> datetime | None:
        try:
            exif = image.getexif()
            candidates: list[Any] = [exif.get(36867), exif.get(36868)]
            try:
                exif_ifd = exif.get_ifd(0x8769)
                candidates.extend(
                    [exif_ifd.get(36867), exif_ifd.get(36868)]
                )
            except (KeyError, TypeError, ValueError):
                pass
        except (AttributeError, OSError, ValueError):
            return None

        for value in candidates:
            parsed = self._parse_datetime(value)
            if parsed is not None:
                return parsed
        return None

    def _probe_video(self, path: Path) -> VideoMetadata:
        command = [
            FFPROBE_BIN,
            "-v",
            "error",
            "-select_streams",
            "v:0",
            "-show_entries",
            (
                "stream=width,height,duration:stream_tags=creation_time:"
                "format=duration:format_tags=creation_time"
            ),
            "-of",
            "json",
            str(path),
        ]
        try:
            completed = subprocess.run(
                command,
                capture_output=True,
                text=True,
                timeout=30,
                check=False,
            )
        except FileNotFoundError as exc:
            raise MediaProcessingError(
                f"ffprobe is not installed or not executable: {FFPROBE_BIN}"
            ) from exc
        except subprocess.TimeoutExpired as exc:
            raise MediaProcessingError(f"ffprobe timed out for {path.name}") from exc

        if completed.returncode != 0:
            raise MediaProcessingError(
                f"ffprobe failed for {path.name}: {completed.stderr.strip()}"
            )

        try:
            payload = json.loads(completed.stdout)
            stream = payload["streams"][0]
            width = int(stream.get("width") or 0)
            height = int(stream.get("height") or 0)
            format_info = payload.get("format") or {}
            duration = self._parse_float(
                stream.get("duration") or format_info.get("duration")
            )
        except (KeyError, IndexError, TypeError, ValueError, json.JSONDecodeError) as exc:
            raise MediaProcessingError(
                f"invalid ffprobe output for {path.name}"
            ) from exc

        tags = stream.get("tags") or {}
        format_tags = format_info.get("tags") or {}
        embedded = self._parse_datetime(
            tags.get("creation_time") or format_tags.get("creation_time")
        )
        return VideoMetadata(
            duration=duration,
            width=width,
            height=height,
            embedded_taken_at=embedded,
        )

    def _write_video_webp(self, source: Path, target: Path) -> None:
        target.parent.mkdir(parents=True, exist_ok=True)
        target_tmp = target.with_name(f".{target.stem}.{uuid.uuid4().hex}.webp")
        png_tmp = target.with_name(f".{target.stem}.{uuid.uuid4().hex}.png")

        try:
            for seek_seconds in (1.0, 0.0):
                if self._ffmpeg_webp(source, target_tmp, seek_seconds):
                    target_tmp.replace(target)
                    return

                if self._ffmpeg_png(source, png_tmp, seek_seconds):
                    with Image.open(png_tmp) as frame:
                        self._write_pillow_webp(frame, target_tmp)
                    target_tmp.replace(target)
                    return

            raise MediaProcessingError(
                f"ffmpeg could not extract a frame from {source.name}"
            )
        finally:
            target_tmp.unlink(missing_ok=True)
            png_tmp.unlink(missing_ok=True)

    def _ffmpeg_webp(self, source: Path, target: Path, seek: float) -> bool:
        command = self._ffmpeg_frame_command(source, target, seek)
        command[command.index("-f") : command.index("-f")] = [
            "-c:v",
            "libwebp",
            "-quality",
            "82",
        ]
        return self._run_ffmpeg(command) and target.exists()

    def _ffmpeg_png(self, source: Path, target: Path, seek: float) -> bool:
        command = self._ffmpeg_frame_command(source, target, seek)
        return self._run_ffmpeg(command) and target.exists()

    @staticmethod
    def _ffmpeg_frame_command(
        source: Path, target: Path, seek: float
    ) -> list[str]:
        return [
            FFMPEG_BIN,
            "-hide_banner",
            "-loglevel",
            "error",
            "-y",
            "-ss",
            f"{seek:.3f}",
            "-i",
            str(source),
            "-frames:v",
            "1",
            "-vf",
            (
                "scale=w='min(600,iw)':h='min(600,ih)':"
                "force_original_aspect_ratio=decrease"
            ),
            "-an",
            "-f",
            "image2",
            str(target),
        ]

    @staticmethod
    def _run_ffmpeg(command: list[str]) -> bool:
        try:
            completed = subprocess.run(
                command,
                capture_output=True,
                text=True,
                timeout=90,
                check=False,
            )
        except FileNotFoundError as exc:
            raise MediaProcessingError(
                f"ffmpeg is not installed or not executable: {FFMPEG_BIN}"
            ) from exc
        except subprocess.TimeoutExpired:
            logger.warning("ffmpeg frame extraction timed out")
            return False

        if completed.returncode != 0:
            logger.debug(
                "ffmpeg frame extraction failed: %s", completed.stderr.strip()
            )
            return False
        return True

    def _write_pillow_webp(self, image: Image.Image, target: Path) -> None:
        target.parent.mkdir(parents=True, exist_ok=True)
        thumb = image.copy()
        if thumb.mode in {"RGBA", "LA"}:
            background = Image.new("RGB", thumb.size, (255, 255, 255))
            alpha = thumb.getchannel("A")
            background.paste(thumb, mask=alpha)
            thumb = background
        elif thumb.mode != "RGB":
            thumb = thumb.convert("RGB")

        thumb.thumbnail((600, 600), Image.Resampling.LANCZOS)
        temp_path = target.with_name(f".{target.stem}.{uuid.uuid4().hex}.tmp")
        try:
            thumb.save(
                temp_path,
                format="WEBP",
                quality=82,
                method=6,
            )
            os_replace(temp_path, target)
        finally:
            temp_path.unlink(missing_ok=True)

    def _resolve_taken_at(
        self,
        path: Path,
        *,
        embedded_taken_at: datetime | None,
    ) -> datetime:
        if embedded_taken_at is not None:
            return embedded_taken_at

        file_name_taken_at = self._taken_at_from_file_name(path.name)
        if file_name_taken_at is not None:
            return file_name_taken_at

        return datetime.fromtimestamp(path.stat().st_mtime)

    def _taken_at_from_file_name(self, file_name: str) -> datetime | None:
        for match in _DATE_PATTERN.finditer(file_name):
            try:
                year = int(match.group("year"))
                month = int(match.group("month"))
                day = int(match.group("day"))
                hour = int(match.group("hour") or 0)
                minute = int(match.group("minute") or 0)
                second = int(match.group("second") or 0)
                return datetime(year, month, day, hour, minute, second)
            except ValueError:
                continue
        return None

    def _thumbnail_target(
        self,
        username: str,
        file_hash: str,
        taken_at: datetime,
    ) -> tuple[str, Path]:
        relative = Path(username, f"{taken_at:%Y}", f"{file_hash}.webp")
        return relative.as_posix(), self.thumbnails_dir / relative

    def remove_user_thumbnail(
        self,
        username: str,
        file_hash: str,
        taken_at: datetime,
    ) -> bool:
        """Delete only one member's thumbnail for a hash."""
        self._validate_username(username)
        if not re.fullmatch(r"[a-fA-F0-9]{64}", file_hash):
            raise MediaProcessingError("file_hash must be a SHA256 value")
        _, target = self._thumbnail_target(
            username,
            file_hash.lower(),
            taken_at,
        )
        try:
            target.unlink()
        except FileNotFoundError:
            return False
        except OSError as exc:
            logger.warning("Cannot remove scoped thumbnail %s: %s", target, exc)
            return False
        return True

    @staticmethod
    def _validate_username(username: str) -> None:
        if (
            not username
            or Path(username).name != username
            or username in {".", ".."}
            or "\x00" in username
        ):
            raise MediaProcessingError("invalid thumbnail owner username")

    @staticmethod
    def _parse_datetime(value: Any) -> datetime | None:
        if not value:
            return None
        if isinstance(value, bytes):
            try:
                text = value.decode("utf-8")
            except UnicodeDecodeError:
                return None
        else:
            text = str(value)
        text = text.strip().strip("\x00")
        if not text:
            return None

        for date_format in (
            "%Y:%m:%d %H:%M:%S",
            "%Y-%m-%d %H:%M:%S",
            "%Y-%m-%dT%H:%M:%S",
        ):
            try:
                return datetime.strptime(text[:19], date_format)
            except ValueError:
                continue

        try:
            parsed = datetime.fromisoformat(text.replace("Z", "+00:00"))
            return parsed.replace(tzinfo=None)
        except ValueError:
            return None

    @staticmethod
    def _parse_float(value: Any) -> float:
        try:
            return max(0.0, float(value or 0))
        except (TypeError, ValueError):
            return 0.0


def os_replace(source: Path, target: Path) -> None:
    """Kept as a tiny seam for tests that need to simulate atomic replace."""
    source.replace(target)

