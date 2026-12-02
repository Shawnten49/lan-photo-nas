from __future__ import annotations

import json
import os
import shutil
import sys
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parent.parent
APP_NAME = "LanPhotoNAS"


class StorageConfigurationError(RuntimeError):
    pass


def get_resource_path(relative_path: str | Path) -> Path:
    """Resolve bundled read-only resources in development and PyInstaller."""
    relative = Path(relative_path)
    if getattr(sys, "frozen", False):
        bundle_root = Path(getattr(sys, "_MEIPASS", Path(sys.executable).parent))
        return bundle_root / relative

    candidate = PROJECT_ROOT / relative
    if candidate.exists():
        return candidate
    if relative.parts and relative.parts[0] == "web_dist":
        return PROJECT_ROOT / "web" / "dist" / Path(*relative.parts[1:])
    if relative.parts and relative.parts[0] == "bin":
        packaged_source = PROJECT_ROOT / "backend" / "bin" / Path(*relative.parts[1:])
        if packaged_source.exists():
            return packaged_source
        return PROJECT_ROOT / "bin" / Path(*relative.parts[1:])
    return candidate


def get_app_config_dir() -> Path:
    """Return the platform-specific configuration and default data directory."""
    if sys.platform == "darwin":
        path = Path.home() / "Library" / "Application Support" / APP_NAME
    elif sys.platform.startswith("win"):
        local_app_data = os.getenv("LOCALAPPDATA")
        path = (
            Path(local_app_data)
            if local_app_data
            else Path.home() / "AppData" / "Local"
        ) / APP_NAME
    else:
        path = Path(os.getenv("XDG_DATA_HOME", Path.home() / ".local" / "share")) / APP_NAME
    path.mkdir(parents=True, exist_ok=True)
    return path


def get_user_data_dir() -> Path:
    """Return the active writable data root, honoring settings.json."""
    configured_override = os.getenv("LANPHOTO_DATA_DIR", "").strip()
    if configured_override:
        data_root = _absolute_path(configured_override, get_app_config_dir())
    else:
        settings = _load_settings()
        configured_storage = str(settings.get("storage_root") or "").strip()
        data_root = (
            _absolute_path(configured_storage, get_app_config_dir())
            if configured_storage
            else get_app_config_dir()
        )
    ensure_data_dirs(data_root)
    return data_root


def get_settings_path() -> Path:
    return get_app_config_dir() / "settings.json"


def ensure_data_dirs(data_root: Path | None = None) -> Path:
    root = data_root or _resolve_unchecked_data_root()
    for name in ("thumbnails", "temp", "pictures", "face_avatars", "logs"):
        (root / name).mkdir(parents=True, exist_ok=True)
    (root / "database.db").parent.mkdir(parents=True, exist_ok=True)
    return root


def get_binary_path(name: str) -> Path:
    executable_name = f"{name}.exe" if sys.platform.startswith("win") else name
    bundled = get_resource_path(Path("bin") / executable_name)
    if bundled.is_file():
        if not sys.platform.startswith("win"):
            try:
                bundled.chmod(bundled.stat().st_mode | 0o111)
            except OSError:
                pass
        return bundled

    found = shutil.which(name)
    return Path(found) if found else bundled


def _resolve_unchecked_data_root() -> Path:
    override = os.getenv("LANPHOTO_DATA_DIR", "").strip()
    if override:
        return _absolute_path(override, get_app_config_dir())
    settings = _load_settings()
    configured = str(settings.get("storage_root") or "").strip()
    if configured:
        return _absolute_path(configured, get_app_config_dir())
    return get_app_config_dir()


def _load_settings() -> dict:
    config_dir = get_app_config_dir()
    path = config_dir / "settings.json"
    if not path.is_file():
        path.write_text(
            json.dumps({"storage_root": None}, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
        return {"storage_root": None}
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise StorageConfigurationError(
            f"无法读取配置文件 {path}: {exc}"
        ) from exc
    if not isinstance(payload, dict):
        raise StorageConfigurationError(f"配置文件格式错误: {path}")
    return payload


def _absolute_path(value: str, base: Path) -> Path:
    expanded = Path(os.path.expandvars(os.path.expanduser(value.strip())))
    return expanded if expanded.is_absolute() else (base / expanded).resolve()
