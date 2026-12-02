from __future__ import annotations

import ipaddress
import platform
import socket

import psutil
from fastapi import APIRouter, Depends

from .. import ai_capabilities
from ..auth import get_current_user
from ..config import APP_PORT, DATA_DIR, DEVICE_NAME
from ..models import User
from ..schemas import CapabilitiesResponse, NetworkInfoResponse


router = APIRouter(prefix="/api/system", tags=["system"])

_EXCLUDED_INTERFACE_PARTS = (
    "lo",
    "docker",
    "br-",
    "veth",
    "virbr",
    "vmnet",
    "vboxnet",
    "utun",
    "tun",
    "tap",
    "tailscale",
    "zerotier",
    "zt",
    "awdl",
    "llw",
    "anpi",
)


@router.get("/network_info", response_model=NetworkInfoResponse)
async def network_info(
    _user: User = Depends(get_current_user),
) -> NetworkInfoResponse:
    return NetworkInfoResponse(
        ips=collect_lan_ipv4_addresses(),
        port=APP_PORT,
        device_name=DEVICE_NAME,
        os_type=current_os_type(),
        default_storage_path=str(DATA_DIR.resolve()),
    )


@router.get("/capabilities", response_model=CapabilitiesResponse)
async def capabilities(
    _user: User = Depends(get_current_user),
) -> CapabilitiesResponse:
    return CapabilitiesResponse(
        face_recognition=ai_capabilities.AI_FACE_ENABLED,
    )


def current_os_type() -> str:
    """Return a stable client-facing operating-system identifier."""
    system = platform.system().strip().lower()
    if system == "darwin":
        return "macos"
    if system == "windows":
        return "windows"
    if system == "linux":
        return "linux"
    return "other"


def collect_lan_ipv4_addresses() -> list[str]:
    """Return active private IPv4 addresses in primary LAN priority order."""
    candidates: set[str] = set()
    stats = psutil.net_if_stats()
    for interface_name, addresses in psutil.net_if_addrs().items():
        normalized_name = interface_name.casefold()
        if any(part in normalized_name for part in _EXCLUDED_INTERFACE_PARTS):
            continue
        interface_stats = stats.get(interface_name)
        if interface_stats is not None and not interface_stats.isup:
            continue
        for address in addresses:
            if address.family != socket.AF_INET:
                continue
            value = address.address.split("%", 1)[0]
            parsed = _private_ipv4(value)
            if parsed is not None:
                candidates.add(str(parsed))

    if not candidates:
        try:
            fallback = socket.gethostbyname(socket.gethostname())
        except OSError:
            fallback = ""
        parsed = _private_ipv4(fallback)
        if parsed is not None:
            candidates.add(str(parsed))

    return sorted(candidates, key=_address_sort_key)


def _private_ipv4(value: str) -> ipaddress.IPv4Address | None:
    try:
        parsed = ipaddress.ip_address(value)
    except ValueError:
        return None
    if (
        not isinstance(parsed, ipaddress.IPv4Address)
        or parsed.is_loopback
        or parsed.is_link_local
        or not parsed.is_private
    ):
        return None
    return parsed


def _address_sort_key(value: str) -> tuple[int, int]:
    address = ipaddress.IPv4Address(value)
    octets = tuple(int(part) for part in value.split("."))
    if octets[:2] == (192, 168):
        priority = 0
    elif octets[0] == 10:
        priority = 1
    elif octets[0] == 172 and 16 <= octets[1] <= 31:
        priority = 2
    else:
        priority = 3
    return priority, int(address)
