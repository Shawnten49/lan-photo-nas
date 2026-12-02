from __future__ import annotations

import os
import socket
from pathlib import Path

from .app_paths import get_binary_path, get_resource_path, get_user_data_dir


PROJECT_ROOT = Path(__file__).resolve().parent.parent
DATA_DIR = get_user_data_dir()
DATABASE_PATH = DATA_DIR / "database.db"
THUMBNAILS_DIR = DATA_DIR / "thumbnails"
TEMP_DIR = DATA_DIR / "temp"
PICTURES_DIR = DATA_DIR / "pictures"
FACE_AVATARS_DIR = DATA_DIR / "face_avatars"
JWT_SECRET_PATH = DATA_DIR / ".jwt_secret"
LOGS_DIR = DATA_DIR / "logs"
WEB_DIST_DIR = get_resource_path("web_dist")

APP_HOST = os.getenv("LANPHOTO_HOST", "0.0.0.0")
APP_PORT = int(os.getenv("LANPHOTO_PORT", "8000"))
DEVICE_NAME = os.getenv("LANPHOTO_DEVICE_NAME", socket.gethostname())
DISK_SCAN_INTERVAL_SECONDS = float(
    os.getenv("LANPHOTO_DISK_SCAN_INTERVAL", "30")
)
DEFAULT_CHUNK_SIZE = 4 * 1024 * 1024

FFMPEG_BIN = os.getenv("LANPHOTO_FFMPEG") or str(get_binary_path("ffmpeg"))
FFPROBE_BIN = os.getenv("LANPHOTO_FFPROBE") or str(get_binary_path("ffprobe"))


def ensure_data_dirs() -> None:
    """Create all project-owned runtime directories."""
    for directory in (
        DATA_DIR,
        THUMBNAILS_DIR,
        TEMP_DIR,
        PICTURES_DIR,
        FACE_AVATARS_DIR,
        LOGS_DIR,
    ):
        directory.mkdir(parents=True, exist_ok=True)

