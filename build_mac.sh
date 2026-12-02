#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

PYTHON_BIN="${PYTHON_BIN:-$ROOT_DIR/.venv/bin/python}"
if [[ ! -x "$PYTHON_BIN" ]]; then
    PYTHON_BIN="$(command -v python3.11 || command -v python3.12 || command -v python3)"
fi

if [[ -z "${PYTHON_BIN:-}" ]] || [[ ! -x "$PYTHON_BIN" ]]; then
    echo "error: Python 3.11+ was not found." >&2
    exit 1
fi

echo "[1/7] Validating release version"
"$PYTHON_BIN" scripts/version_tool.py validate
APP_VERSION="$("$PYTHON_BIN" scripts/version_tool.py version)"
APP_BUILD="$("$PYTHON_BIN" scripts/version_tool.py build)"

echo "[2/7] Building Vue management UI"
cd "$ROOT_DIR/web"
npm ci
npm run build
cd "$ROOT_DIR"

echo "[3/7] Generating macOS application and menu-bar icons"
"$PYTHON_BIN" scripts/generate_macos_icons.py \
    --source "$ROOT_DIR/assets/logo_raw.png" \
    --assets-dir "$ROOT_DIR/assets"

echo "[4/7] Installing desktop build dependencies"
"$PYTHON_BIN" -m pip install -r requirements-desktop.txt

echo "[5/7] Preparing bundled ffmpeg/ffprobe"
BIN_DIR="$ROOT_DIR/backend/bin"
mkdir -p "$BIN_DIR"
prepare_binary() {
    local name="$1"
    local override_var="$2"
    local target="$BIN_DIR/$name"
    if [[ ! -x "$target" ]]; then
        local source="${!override_var:-}"
        if [[ -z "$source" ]]; then
            source="$(command -v "$name" || true)"
        fi
        if [[ -z "$source" ]] || [[ ! -f "$source" ]]; then
            echo "error: $name was not found." >&2
            echo "Set $override_var=/path/to/static/$name and retry." >&2
            exit 1
        fi
        cp -L "$source" "$target"
    fi
    chmod +x "$target"
}
prepare_binary ffmpeg FFMPEG_BIN_PATH
prepare_binary ffprobe FFPROBE_BIN_PATH

if otool -L "$BIN_DIR/ffmpeg" | grep -Eq '(/opt/homebrew|/usr/local)/' ||
    otool -L "$BIN_DIR/ffprobe" | grep -Eq '(/opt/homebrew|/usr/local)/'; then
    DYLIBBUNDLER="${DYLIBBUNDLER:-$(command -v dylibbundler || true)}"
    if [[ -z "$DYLIBBUNDLER" ]]; then
        echo "error: FFmpeg has external Homebrew dependencies and dylibbundler is unavailable." >&2
        echo "Install it with: brew install dylibbundler" >&2
        exit 1
    fi
    echo "Bundling FFmpeg dynamic libraries into backend/bin/libs"
    "$DYLIBBUNDLER" \
        -od \
        -b \
        -x "$BIN_DIR/ffmpeg" \
        -x "$BIN_DIR/ffprobe" \
        -d "$BIN_DIR/libs" \
        -p "@executable_path/libs/"
fi

if otool -L "$BIN_DIR/ffmpeg" | grep -Eq '(/opt/homebrew|/usr/local)/' ||
    otool -L "$BIN_DIR/ffprobe" | grep -Eq '(/opt/homebrew|/usr/local)/'; then
    echo "error: FFmpeg dependency rewriting failed." >&2
    exit 1
fi

echo "[6/7] Running PyInstaller"
"$PYTHON_BIN" -m PyInstaller --noconfirm --clean LanPhotoNAS.spec

echo "[7/7] Signing and packaging application bundle"
if command -v codesign >/dev/null 2>&1; then
    codesign --force --deep --sign - "$ROOT_DIR/dist/LanPhotoNAS.app"
fi

BUILT_VERSION="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleShortVersionString' "$ROOT_DIR/dist/LanPhotoNAS.app/Contents/Info.plist")"
BUILT_BUILD="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleVersion' "$ROOT_DIR/dist/LanPhotoNAS.app/Contents/Info.plist")"
if [[ "$BUILT_VERSION" != "$APP_VERSION" || "$BUILT_BUILD" != "$APP_BUILD" ]]; then
    echo "error: macOS bundle version mismatch: $BUILT_VERSION ($BUILT_BUILD)" >&2
    exit 1
fi

if [[ "${CREATE_DMG:-1}" == "1" ]]; then
    echo "[optional] Creating DMG"
    hdiutil create \
        -volname "LanPhotoNAS" \
        -srcfolder "$ROOT_DIR/dist/LanPhotoNAS.app" \
        -ov \
        -format UDZO \
        "$ROOT_DIR/dist/LanPhotoNAS.dmg"

    case "$(uname -m)" in
        arm64) MACOS_ARCH="arm64" ;;
        x86_64) MACOS_ARCH="x64" ;;
        *) MACOS_ARCH="$(uname -m)" ;;
    esac
    cp \
        "$ROOT_DIR/dist/LanPhotoNAS.dmg" \
        "$ROOT_DIR/dist/LanPhotoNAS-v${APP_VERSION}-macOS-${MACOS_ARCH}.dmg"
fi

echo "Build complete:"
echo "  Version: $APP_VERSION (build $APP_BUILD)"
echo "  App: $ROOT_DIR/dist/LanPhotoNAS.app"
if [[ "${CREATE_DMG:-1}" == "1" ]]; then
    echo "  DMG: $ROOT_DIR/dist/LanPhotoNAS.dmg"
    echo "  Versioned DMG: $ROOT_DIR/dist/LanPhotoNAS-v${APP_VERSION}-macOS-${MACOS_ARCH}.dmg"
fi
