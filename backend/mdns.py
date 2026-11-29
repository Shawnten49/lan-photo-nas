from __future__ import annotations

import logging
import socket

from zeroconf import ServiceInfo, Zeroconf


logger = logging.getLogger(__name__)

SERVICE_TYPE = "_lanphoto._tcp.local."


class MDNSServiceAdvertiser:
    def __init__(self, device_name: str, port: int) -> None:
        self.device_name = device_name.strip() or "LanPhotoNAS"
        self.port = port
        self._zeroconf: Zeroconf | None = None
        self._service_info: ServiceInfo | None = None

    def start(self) -> None:
        if self._zeroconf is not None:
            return

        address = _get_lan_address()
        instance_name = _safe_instance_name(self.device_name)
        service_name = f"{instance_name}.{SERVICE_TYPE}"
        host_label = _safe_hostname(self.device_name)
        service_info = ServiceInfo(
            type_=SERVICE_TYPE,
            name=service_name,
            addresses=[socket.inet_aton(address)],
            port=self.port,
            properties={
                "device_name": self.device_name,
                "version": "1",
            },
            server=f"{host_label}.local.",
        )
        zeroconf = Zeroconf()
        try:
            zeroconf.register_service(service_info)
        except Exception:
            zeroconf.close()
            raise

        self._zeroconf = zeroconf
        self._service_info = service_info
        logger.info(
            "mDNS advertised %s on %s:%s",
            SERVICE_TYPE,
            address,
            self.port,
        )

    def stop(self) -> None:
        if self._zeroconf is None:
            return
        try:
            if self._service_info is not None:
                self._zeroconf.unregister_service(self._service_info)
        except Exception:
            logger.exception("Failed to unregister mDNS service")
        finally:
            self._zeroconf.close()
            self._zeroconf = None
            self._service_info = None


def _get_lan_address() -> str:
    for target in (("1.1.1.1", 80), ("8.8.8.8", 80)):
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            sock.connect(target)
            address = sock.getsockname()[0]
            if not address.startswith("127."):
                return address
        except OSError:
            pass
        finally:
            sock.close()

    try:
        address = socket.gethostbyname(socket.gethostname())
        if not address.startswith("127."):
            return address
    except OSError:
        pass
    return "127.0.0.1"


def _safe_hostname(device_name: str) -> str:
    candidate = "".join(
        character if character.isascii() and (
            character.isalnum() or character == "-"
        ) else "-"
        for character in device_name.casefold()
    ).strip("-")
    return (candidate or socket.gethostname() or "lanphotonas")[:63]


def _safe_instance_name(device_name: str) -> str:
    cleaned = device_name.replace(".", "-").replace("/", "-").replace("\\", "-")
    cleaned = cleaned.strip() or "LanPhotoNAS"
    result = ""
    for character in cleaned:
        if len((result + character).encode("utf-8")) > 63:
            break
        result += character
    return result or "LanPhotoNAS"

