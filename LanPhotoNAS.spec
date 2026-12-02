# -*- mode: python ; coding: utf-8 -*-
import json
import os
from pathlib import Path
import re
import sys

from PyInstaller.utils.hooks import (
    collect_data_files,
    collect_dynamic_libs,
    collect_submodules,
)


APP_NAME = "LanPhotoNAS"
PROJECT_ROOT = Path(SPECPATH).resolve()
VERSION_FILE = PROJECT_ROOT / "version.json"
WEB_DIST = PROJECT_ROOT / "web" / "dist"
BIN_DIR = PROJECT_ROOT / "backend" / "bin"
ASSETS_DIR = PROJECT_ROOT / "assets"
SHARED_I18N_DIR = PROJECT_ROOT / "shared" / "i18n"
MACOS_I18N_DIR = PROJECT_ROOT / "desktop_i18n"
ICON_PATH = PROJECT_ROOT / "assets" / "LanPhotoNAS.ico"
MACOS_ICON_PATH = PROJECT_ROOT / "assets" / "app_icon.icns"
BUILD_ONEDIR = os.getenv("LANPHOTO_BUILD_MODE", "onefile").casefold() == "onedir"
WINDOWS_VERSION_FILE = PROJECT_ROOT / "build" / "windows-version-info.txt"

try:
    VERSION_DATA = json.loads(VERSION_FILE.read_text(encoding="utf-8"))
except (OSError, json.JSONDecodeError) as exc:
    raise SystemExit(f"Unable to read {VERSION_FILE}: {exc}") from exc

if not isinstance(VERSION_DATA, dict):
    raise SystemExit(f"{VERSION_FILE} root value must be an object")

APP_VERSION = str(VERSION_DATA.get("version", ""))
APP_BUILD = VERSION_DATA.get("build")
if not re.fullmatch(r"(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)", APP_VERSION):
    raise SystemExit(f"Invalid version in {VERSION_FILE}: {APP_VERSION!r}")
if isinstance(APP_BUILD, bool) or not isinstance(APP_BUILD, int) or APP_BUILD <= 0:
    raise SystemExit(f"Invalid build number in {VERSION_FILE}: {APP_BUILD!r}")

if not (WEB_DIST / "index.html").is_file():
    raise SystemExit(
        f"Vue production build is missing: {WEB_DIST / 'index.html'}. "
        "Run `cd web && npm ci && npm run build` first."
    )

ffmpeg_name = "ffmpeg.exe" if sys.platform.startswith("win") else "ffmpeg"
ffprobe_name = "ffprobe.exe" if sys.platform.startswith("win") else "ffprobe"
for required_binary in (ffmpeg_name, ffprobe_name):
    if not (BIN_DIR / required_binary).is_file():
        raise SystemExit(
            f"Missing bundled binary: {BIN_DIR / required_binary}. "
            "Run the platform build script from the repository root."
        )

if sys.platform.startswith("win") and not WINDOWS_VERSION_FILE.is_file():
    raise SystemExit(
        f"Missing Windows version resource: {WINDOWS_VERSION_FILE}. "
        "Run `python scripts/version_tool.py windows-version-file` first."
    )

datas = [
    (str(WEB_DIST), "web_dist"),
    (str(BIN_DIR), "bin"),
    (str(ASSETS_DIR), "assets"),
    (str(SHARED_I18N_DIR), "shared/i18n"),
    (str(MACOS_I18N_DIR / "en.lproj"), "en.lproj"),
    (str(MACOS_I18N_DIR / "zh-Hans.lproj"), "zh-Hans.lproj"),
    (str(VERSION_FILE), "."),
]
datas += collect_data_files("pillow_heif")
datas += collect_data_files("zeroconf")

binaries = []
binaries += collect_dynamic_libs("pillow_heif")

hiddenimports = [
    "uvicorn.logging",
    "uvicorn.loops.auto",
    "uvicorn.loops.asyncio",
    "uvicorn.protocols.http.auto",
    "uvicorn.protocols.http.h11_impl",
    "uvicorn.protocols.websockets.auto",
    "uvicorn.lifespan.on",
    "zeroconf",
    "zeroconf._utils.ipaddress",
    "zeroconf._handlers.answers",
    "pillow_heif",
    "multipart",
    "python_multipart",
    "aiosqlite",
    "sqlalchemy.dialects.sqlite.aiosqlite",
    "greenlet",
    "pystray",
]
hiddenimports += [
    module
    for module in collect_submodules("backend")
    if not module.startswith("backend.tests")
]
hiddenimports += collect_submodules("uvicorn")
hiddenimports += collect_submodules("zeroconf")
hiddenimports += collect_submodules("pystray")
if sys.platform == "darwin":
    hiddenimports += ["pystray._darwin"]
elif sys.platform.startswith("win"):
    hiddenimports += ["pystray._win32"]
else:
    hiddenimports += ["pystray._xorg"]

analysis = Analysis(
    [str(PROJECT_ROOT / "desktop_main.py")],
    pathex=[str(PROJECT_ROOT)],
    binaries=binaries,
    datas=datas,
    hiddenimports=sorted(set(hiddenimports)),
    hookspath=[],
    hooksconfig={},
    runtime_hooks=[],
    excludes=[
        "insightface",
        "onnxruntime",
        "onnxruntime_silicon",
        "onnx",
        "cv2",
        "sklearn",
        "scipy",
        "skimage",
        "numpy",
        "matplotlib",
        "pandas",
        "torch",
        "tensorflow",
        "tkinter",
        "pytest",
    ],
    noarchive=False,
    optimize=1,
)
pyz = PYZ(analysis.pure)

if sys.platform == "darwin":
    executable = EXE(
        pyz,
        analysis.scripts,
        [],
        exclude_binaries=True,
        name=APP_NAME,
        debug=False,
        bootloader_ignore_signals=False,
        strip=False,
        upx=False,
        console=False,
        disable_windowed_traceback=False,
        target_arch=None,
        codesign_identity=None,
        entitlements_file=None,
    )
    collection = COLLECT(
        executable,
        analysis.binaries,
        analysis.datas,
        strip=False,
        upx=False,
        name=APP_NAME,
    )
    app = BUNDLE(
        collection,
        name=f"{APP_NAME}.app",
        icon=str(MACOS_ICON_PATH) if MACOS_ICON_PATH.is_file() else None,
        bundle_identifier="com.shawnten49.lanphotonas",
        info_plist={
            "CFBundleDisplayName": APP_NAME,
            "CFBundleName": APP_NAME,
            "CFBundleDevelopmentRegion": "en",
            "CFBundleLocalizations": ["en", "zh-Hans"],
            "CFBundleShortVersionString": APP_VERSION,
            "CFBundleVersion": str(APP_BUILD),
            "LSMinimumSystemVersion": "12.0",
            "LSUIElement": True,
            "NSHighResolutionCapable": True,
            "NSLocalNetworkUsageDescription": (
                "LanPhotoNAS needs local network access so phones can connect "
                "to the computer server and transfer photos."
            ),
            "NSPhotoLibraryUsageDescription": (
                "LanPhotoNAS needs photo library access to index media and "
                "generate thumbnails."
            ),
            "NSDocumentsFolderUsageDescription": (
                "LanPhotoNAS needs Documents folder access to read a legacy "
                "library you select."
            ),
            "NSDownloadsFolderUsageDescription": (
                "LanPhotoNAS needs Downloads folder access to read a legacy "
                "library you select."
            ),
            "NSDesktopFolderUsageDescription": (
                "LanPhotoNAS needs Desktop folder access to read a legacy "
                "library you select."
            ),
            "NSRemovableVolumesUsageDescription": (
                "LanPhotoNAS needs removable volume access to archive photos "
                "and videos."
            ),
        },
    )
else:
    icon = str(ICON_PATH) if ICON_PATH.is_file() else None
    if BUILD_ONEDIR:
        executable = EXE(
            pyz,
            analysis.scripts,
            [],
            exclude_binaries=True,
            name=APP_NAME,
            debug=False,
            bootloader_ignore_signals=False,
            strip=False,
            upx=False,
            console=False,
            disable_windowed_traceback=False,
            target_arch=None,
            codesign_identity=None,
            entitlements_file=None,
            icon=icon,
            version=str(WINDOWS_VERSION_FILE),
        )
        collection = COLLECT(
            executable,
            analysis.binaries,
            analysis.datas,
            strip=False,
            upx=False,
            name=APP_NAME,
        )
    else:
        executable = EXE(
            pyz,
            analysis.scripts,
            analysis.binaries,
            analysis.datas,
            [],
            name=APP_NAME,
            debug=False,
            bootloader_ignore_signals=False,
            strip=False,
            upx=False,
            console=False,
            disable_windowed_traceback=False,
            target_arch=None,
            codesign_identity=None,
            entitlements_file=None,
            icon=icon,
            version=str(WINDOWS_VERSION_FILE),
        )
