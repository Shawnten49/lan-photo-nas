from __future__ import annotations

import ctypes
import json
import logging
import os
import socket
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
import webbrowser
from logging.handlers import RotatingFileHandler
from pathlib import Path
from typing import Any

import pystray
import uvicorn
from PIL import Image, ImageDraw

from .app_paths import (
    APP_NAME,
    StorageConfigurationError,
    get_app_config_dir,
    get_resource_path,
    get_user_data_dir,
)
from .i18n import Translator


logger = logging.getLogger(__name__)
RUNTIME_FILE_NAME = "desktop_runtime.json"
INSTANCE_LOCK_NAME = "desktop_instance.lock"


def load_app_version() -> str:
    version_file = get_resource_path("version.json")
    try:
        payload = json.loads(version_file.read_text(encoding="utf-8"))
        version = str(payload["version"]).strip()
    except (OSError, KeyError, TypeError, json.JSONDecodeError) as exc:
        logger.warning("Unable to read application version: %s", exc)
        return "unknown"
    return version or "unknown"


class DesktopUvicornServer(uvicorn.Server):
    def __init__(self, config: uvicorn.Config, started: threading.Event) -> None:
        super().__init__(config)
        self._started = started

    async def startup(self, sockets: list[socket.socket] | None = None) -> None:
        await super().startup(sockets=sockets)
        self._started.set()

    def install_signal_handlers(self) -> None:
        # Uvicorn runs in a non-main thread. Signals and app lifecycle are
        # coordinated by the tray/main thread.
        pass


class SingleInstanceLock:
    def __init__(self, path: Path) -> None:
        self.path = path
        self._handle: Any = None

    def acquire(self) -> bool:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        handle = self.path.open("a+b")
        try:
            if sys.platform.startswith("win"):
                import msvcrt

                handle.seek(0)
                if handle.read(1) == b"":
                    handle.write(b"0")
                    handle.flush()
                handle.seek(0)
                msvcrt.locking(handle.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl

                fcntl.flock(handle.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        except (OSError, BlockingIOError):
            handle.close()
            return False
        self._handle = handle
        return True

    def release(self) -> None:
        if self._handle is None:
            return
        try:
            if sys.platform.startswith("win"):
                import msvcrt

                self._handle.seek(0)
                msvcrt.locking(self._handle.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                import fcntl

                fcntl.flock(self._handle.fileno(), fcntl.LOCK_UN)
        finally:
            self._handle.close()
            self._handle = None


def main() -> int:
    translator = Translator()
    try:
        data_dir = get_user_data_dir()
    except StorageConfigurationError as exc:
        show_native_error(str(exc), translator)
        return 1

    configure_logging(data_dir, translator)
    config_dir = get_app_config_dir()
    runtime_file = config_dir / RUNTIME_FILE_NAME
    instance_lock = SingleInstanceLock(config_dir / INSTANCE_LOCK_NAME)

    if not instance_lock.acquire():
        open_browser_for_existing_instance(runtime_file)
        return 0

    server: DesktopUvicornServer | None = None
    server_thread: threading.Thread | None = None
    try:
        port = choose_available_port(_preferred_port(), translator)
        os.environ["LANPHOTO_PORT"] = str(port)
        write_runtime_file(runtime_file, port)

        # Import after LANPHOTO_PORT is set so config, mDNS and the Web QR
        # endpoint all agree on the selected port. A direct import also lets
        # PyInstaller discover every backend router and package dependency.
        from .main import app as fastapi_app

        started = threading.Event()
        uvicorn_config = uvicorn.Config(
            fastapi_app,
            host=os.getenv("LANPHOTO_HOST", "0.0.0.0"),
            port=port,
            log_config=None,
            log_level=os.getenv("LANPHOTO_LOG_LEVEL", "info"),
            access_log=False,
            lifespan="on",
        )
        server = DesktopUvicornServer(uvicorn_config, started)
        server_thread = threading.Thread(
            target=server.run,
            name="lanphotonas-uvicorn",
            daemon=True,
        )
        server_thread.start()

        if not started.wait(timeout=20):
            raise RuntimeError(translator.get("desktop.startingTimeout"))
        logger.info("LanPhotoNAS desktop server started on port %s", port)

        tray_icon = build_tray_icon(
            port=port,
            data_dir=data_dir,
            server=server,
            translator=translator,
        )
        monitor = threading.Thread(
            target=monitor_server,
            args=(server_thread, tray_icon),
            name="lanphotonas-server-monitor",
            daemon=True,
        )
        monitor.start()
        tray_icon.run(setup=lambda icon: setup_tray_icon(icon, translator))
        return 0
    except Exception as exc:
        logger.exception("LanPhotoNAS desktop startup failed")
        show_native_error(
            translator.get("desktop.startFailed", error=str(exc)),
            translator,
        )
        return 1
    finally:
        if server is not None:
            server.should_exit = True
        if server_thread is not None and server_thread.is_alive():
            server_thread.join(timeout=12)
        runtime_file.unlink(missing_ok=True)
        instance_lock.release()


def build_tray_icon(
    *,
    port: int,
    data_dir: Path,
    server: DesktopUvicornServer,
    translator: Translator,
) -> pystray.Icon:
    base_url = f"http://127.0.0.1:{port}"
    app_version = load_app_version()
    about_dialog_lock = threading.Lock()

    def open_admin(icon: pystray.Icon, _item: pystray.MenuItem) -> None:
        webbrowser.open(base_url)

    def open_qr(icon: pystray.Icon, _item: pystray.MenuItem) -> None:
        webbrowser.open(f"{base_url}/?connect=phone")

    def open_data(icon: pystray.Icon, _item: pystray.MenuItem) -> None:
        open_folder(data_dir)

    def exit_app(icon: pystray.Icon, _item: pystray.MenuItem) -> None:
        server.should_exit = True
        icon.stop()

    def show_about(_icon: pystray.Icon, _item: pystray.MenuItem) -> None:
        title = translator.get("desktop.about")
        message = translator.get(
            "desktop.aboutBody",
            version=app_version,
        )

        # macOS keeps the original native dialog flow.
        if sys.platform != "win32":
            show_native_message(title, message)
            return

        # Keep the pystray menu thread responsive and avoid opening duplicate
        # modal message boxes from repeated menu activation.
        if not about_dialog_lock.acquire(blocking=False):
            return

        def display_windows_about() -> None:
            try:
                show_windows_message_box(title, message)
            finally:
                about_dialog_lock.release()

        try:
            threading.Thread(
                target=display_windows_about,
                name="lanphotonas-about-dialog",
                daemon=True,
            ).start()
        except Exception:
            about_dialog_lock.release()
            logger.exception("Unable to start the Windows About dialog")

    def set_language(language: str):
        def callback(icon: pystray.Icon, _item: pystray.MenuItem) -> None:
            translator.set_language(language)
            icon.menu = build_menu()
            icon.update_menu()
        return callback

    def build_menu() -> pystray.Menu:
        return pystray.Menu(
            pystray.MenuItem(
                translator.get("desktop.status", port=port),
                None,
                enabled=False,
            ),
            pystray.MenuItem(
                translator.get("desktop.openWeb"),
                open_admin,
                default=True,
            ),
            pystray.MenuItem(translator.get("desktop.qr"), open_qr),
            pystray.MenuItem(
                translator.get("desktop.preferences"),
                open_admin,
            ),
            pystray.MenuItem(translator.get("desktop.about"), show_about),
            pystray.MenuItem(
                translator.get("desktop.language"),
                pystray.Menu(
                    pystray.MenuItem(
                        "简体中文",
                        set_language("zh"),
                        checked=lambda _item: translator.language == "zh",
                        radio=True,
                    ),
                    pystray.MenuItem(
                        "English",
                        set_language("en"),
                        checked=lambda _item: translator.language == "en",
                        radio=True,
                    ),
                ),
            ),
            pystray.Menu.SEPARATOR,
            pystray.MenuItem(translator.get("desktop.openData"), open_data),
            pystray.MenuItem(translator.get("desktop.quit"), exit_app),
        )

    menu = build_menu()
    tray_icon_source: Image.Image
    tray_icon_path = get_resource_path(
        "assets/tray_iconTemplate.png"
        if sys.platform == "darwin"
        else "assets/LanPhotoNAS.ico"
    )
    if tray_icon_path.is_file():
        with Image.open(tray_icon_path) as source:
            tray_icon_source = source.convert("RGBA").copy()
    else:
        tray_icon_source = create_tray_image()
    return pystray.Icon(APP_NAME, tray_icon_source, APP_NAME, menu)


def create_tray_image(size: int = 64) -> Image.Image:
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    margin = 8
    body = (margin, 18, size - margin, size - 10)
    fill = (0, 0, 0, 255) if sys.platform == "darwin" else (30, 70, 48, 255)
    draw.rounded_rectangle(body, radius=9, fill=fill)
    draw.rounded_rectangle((17, 10, size - 17, 22), radius=5, fill=fill)
    lens_radius = 11
    center = (size // 2, 38)
    draw.ellipse(
        (
            center[0] - lens_radius,
            center[1] - lens_radius,
            center[0] + lens_radius,
            center[1] + lens_radius,
        ),
        outline=(255, 255, 255, 255),
        width=4,
    )
    return image


def mark_macos_template_icon(icon: pystray.Icon) -> None:
    if sys.platform != "darwin":
        return
    image = getattr(icon, "_icon_image", None)
    if image is None:
        status_item = getattr(icon, "_status_item", None)
        button = status_item.button() if status_item is not None else None
        image = button.image() if button is not None else None
    set_template = getattr(image, "setTemplate_", None)
    if callable(set_template):
        set_template(True)


def apply_macos_template_status_image(icon: pystray.Icon) -> None:
    """Install 1x/2x black-on-transparent template representations."""
    if sys.platform != "darwin":
        return
    try:
        from AppKit import NSBitmapImageRep, NSImage, NSMakeSize
        from Foundation import NSData

        one_x = get_resource_path("assets/tray_iconTemplate.png")
        two_x = get_resource_path("assets/tray_iconTemplate@2x.png")
        if not one_x.is_file() or not two_x.is_file():
            mark_macos_template_icon(icon)
            return

        logical_size = NSMakeSize(22.0, 22.0)
        ns_image = NSImage.alloc().initWithSize_(logical_size)
        for path in (one_x, two_x):
            data = NSData.dataWithContentsOfFile_(str(path))
            representation = (
                NSBitmapImageRep.alloc().initWithData_(data)
                if data is not None
                else None
            )
            if representation is None:
                continue
            representation.setSize_(logical_size)
            ns_image.addRepresentation_(representation)

        ns_image.setSize_(logical_size)
        ns_image.setTemplate_(True)
        status_item = getattr(icon, "_status_item", None)
        button = status_item.button() if status_item is not None else None
        if button is None:
            raise RuntimeError("macOS status item is unavailable")
        button.setImage_(ns_image)
        icon._icon_image = ns_image
    except Exception:
        logger.exception("Unable to install the macOS template tray icon")
        mark_macos_template_icon(icon)


def setup_tray_icon(
    icon: pystray.Icon,
    translator: Translator | None = None,
) -> None:
    icon.visible = True
    apply_macos_template_status_image(icon)
    logger.info(
        (translator or Translator()).get("desktop.trayVisible")
    )


def configure_logging(data_dir: Path, translator: Translator) -> None:
    log_dir = data_dir / "logs"
    log_dir.mkdir(parents=True, exist_ok=True)
    log_path = log_dir / "app.log"
    handler = RotatingFileHandler(
        log_path,
        maxBytes=2 * 1024 * 1024,
        backupCount=3,
        encoding="utf-8",
    )
    handler.setFormatter(
        logging.Formatter(
            "%(asctime)s %(levelname)s [%(name)s] %(message)s"
        )
    )
    root_logger = logging.getLogger()
    root_logger.handlers.clear()
    root_logger.addHandler(handler)
    root_logger.setLevel(logging.INFO)

    # Windowed PyInstaller builds have no console streams. Replace them even
    # when a bootloader provides placeholder objects so Uvicorn and libraries
    # cannot write to an invalid Windows console handle.
    if sys.stdout is None or getattr(sys, "frozen", False):
        sys.stdout = LogStream(logger, "stdout")
    if sys.stderr is None or getattr(sys, "frozen", False):
        sys.stderr = LogStream(logger, "stderr")
    logger.info(translator.get("desktop.logging", path=log_path))


class LogStream:
    def __init__(self, target_logger: logging.Logger, name: str) -> None:
        self._logger = target_logger
        self._name = name

    def write(self, message: str) -> int:
        if message:
            self._logger.info("[%s] %s", self._name, message.rstrip())
        return len(message)

    def flush(self) -> None:
        return

    def isatty(self) -> bool:
        return False


def choose_available_port(preferred: int, translator: Translator) -> int:
    for port in range(preferred, min(preferred + 20, 65536)):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
            probe.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            try:
                probe.bind(("0.0.0.0", port))
            except OSError:
                continue
        return port
    raise RuntimeError(
        translator.get(
            "desktop.portUnavailable",
            start=preferred,
            end=preferred + 19,
        )
    )


def _preferred_port() -> int:
    try:
        port = int(os.getenv("LANPHOTO_PORT", "8000"))
    except ValueError:
        port = 8000
    return port if 1 <= port <= 65535 else 8000


def write_runtime_file(path: Path, port: int) -> None:
    path.write_text(
        json.dumps(
            {"pid": os.getpid(), "port": port},
            ensure_ascii=False,
        )
        + "\n",
        encoding="utf-8",
    )


def open_browser_for_existing_instance(runtime_file: Path) -> None:
    port = _preferred_port()
    try:
        payload = json.loads(runtime_file.read_text(encoding="utf-8"))
        port = int(payload.get("port", port))
    except (OSError, ValueError, TypeError, json.JSONDecodeError):
        pass
    url = f"http://127.0.0.1:{port}"
    wait_for_http(url, timeout_seconds=4)
    webbrowser.open(url)


def wait_for_http(base_url: str, timeout_seconds: float) -> bool:
    deadline = time.monotonic() + timeout_seconds
    while time.monotonic() < deadline:
        try:
            with urllib.request.urlopen(
                f"{base_url}/api/ping",
                timeout=0.8,
            ) as response:
                if response.status == 200:
                    return True
        except (OSError, urllib.error.URLError):
            time.sleep(0.2)
    return False


def open_folder(path: Path) -> None:
    path.mkdir(parents=True, exist_ok=True)
    if sys.platform == "darwin":
        subprocess.Popen(["open", str(path)])
    elif sys.platform.startswith("win"):
        os.startfile(str(path))  # type: ignore[attr-defined]
    else:
        subprocess.Popen(["xdg-open", str(path)])


def show_native_error(
    message: str,
    translator: Translator | None = None,
) -> None:
    logger.error(message)
    show_native_message(APP_NAME, message, error=True)


def show_windows_message_box(title: str, message: str) -> None:
    try:
        message_box = ctypes.windll.user32.MessageBoxW
        message_box.argtypes = [
            ctypes.c_void_p,
            ctypes.c_wchar_p,
            ctypes.c_wchar_p,
            ctypes.c_uint,
        ]
        message_box.restype = ctypes.c_int
        message_box(
            ctypes.c_void_p(0),
            message,
            title,
            0x00000040 | 0x00000000,
        )
    except Exception:
        logger.exception("Could not show Windows About dialog")


def show_native_message(
    title: str,
    message: str,
    *,
    error: bool = False,
) -> None:
    try:
        if sys.platform == "darwin":
            escaped = message.replace("\\", "\\\\").replace('"', '\\"')
            subprocess.run(
                [
                    "osascript",
                    "-e",
                    f'display alert "{title}" message "{escaped}"',
                ],
                check=False,
            )
        elif sys.platform.startswith("win"):
            ctypes.windll.user32.MessageBoxW(
                0,
                message,
                title,
                0x10 if error else 0x40,
            )
    except Exception:
        logger.exception("Could not show native message dialog")


def monitor_server(
    server_thread: threading.Thread,
    tray_icon: pystray.Icon,
) -> None:
    server_thread.join()
    if tray_icon.visible:
        tray_icon.stop()


if __name__ == "__main__":
    raise SystemExit(main())
