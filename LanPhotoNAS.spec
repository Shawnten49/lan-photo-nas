# -*- mode: python ; coding: utf-8 -*-
import os
from pathlib import Path
import sys

from PyInstaller.utils.hooks import (
    collect_data_files,
    collect_dynamic_libs,
    collect_submodules,
)


APP_NAME = "LanPhotoNAS"
PROJECT_ROOT = Path(SPECPATH).resolve()
WEB_DIST = PROJECT_ROOT / "web" / "dist"
BIN_DIR = PROJECT_ROOT / "backend" / "bin"
ASSETS_DIR = PROJECT_ROOT / "assets"
ICON_PATH = PROJECT_ROOT / "assets" / "LanPhotoNAS.ico"
BUILD_ONEDIR = os.getenv("LANPHOTO_BUILD_MODE", "onefile").casefold() == "onedir"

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

datas = [
    (str(WEB_DIST), "web_dist"),
    (str(BIN_DIR), "bin"),
    (str(ASSETS_DIR), "assets"),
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
hiddenimports += collect_submodules("backend")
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
    excludes=["tkinter", "pytest"],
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
        icon=None,
        bundle_identifier="com.shawnten49.lanphotonas",
        info_plist={
            "CFBundleDisplayName": APP_NAME,
            "CFBundleName": APP_NAME,
            "CFBundleShortVersionString": "0.4.0",
            "CFBundleVersion": "1",
            "LSMinimumSystemVersion": "12.0",
            "LSUIElement": True,
            "NSHighResolutionCapable": True,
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
        )
