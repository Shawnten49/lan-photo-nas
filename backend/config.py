from __future__ import annotations

import os
import socket
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parent.parent
DATA_DIR = PROJECT_ROOT / "data"
DATABASE_PATH = DATA_DIR / "database.db"
THUMBNAILS_DIR = DATA_DIR / "thumbnails"
TEMP_DIR = DATA_DIR / "temp"
PICTURES_DIR = DATA_DIR / "pictures"
JWT_SECRET_PATH = DATA_DIR / ".jwt_secret"
WEB_DIST_DIR = PROJECT_ROOT / "web" / "dist"

APP_HOST = os.getenv("LANPHOTO_HOST", "0.0.0.0")
APP_PORT = int(os.getenv("LANPHOTO_PORT", "8000"))
DEVICE_NAME = os.getenv("LANPHOTO_DEVICE_NAME", socket.gethostname())
DISK_SCAN_INTERVAL_SECONDS = float(
    os.getenv("LANPHOTO_DISK_SCAN_INTERVAL", "30")
)
DEFAULT_CHUNK_SIZE = 4 * 1024 * 1024

FFMPEG_BIN = os.getenv("LANPHOTO_FFMPEG", "ffmpeg")
FFPROBE_BIN = os.getenv("LANPHOTO_FFPROBE", "ffprobe")


def ensure_data_dirs() -> None:
    """Create all project-owned runtime directories."""
    for directory in (DATA_DIR, THUMBNAILS_DIR, TEMP_DIR, PICTURES_DIR):
        directory.mkdir(parents=True, exist_ok=True)

