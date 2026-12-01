from __future__ import annotations

import asyncio
import base64
import binascii
import hashlib
import json
import logging
import os
import tempfile
import threading
from datetime import date
from pathlib import Path
from typing import Any

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from .config import DATA_DIR
from .database import AsyncSessionLocal
from .models import MediaItem


logger = logging.getLogger(__name__)

TRIAL_LIMIT = 100
LICENSE_PREFIX = "LPN-"
LICENSE_FILE_NAME = "license.key"
MAX_LICENSE_CHARS = 16_384
REQUIRED_PAYLOAD_FIELDS = frozenset({"id", "tier", "issued"})
TRIAL_LIMIT_ERROR = {
    "error": "trial_limit_reached",
    "message": "免费试用版最多支持备份 100 个文件，请激活专业版解锁无限容量",
}
PRO_FEATURE_ERROR = {
    "error": "pro_feature_required",
    "message": "移动硬盘冷归档与历史图库接管为专业版功能",
}

# The public key is split only to avoid an obvious single-line constant in
# binaries. Ed25519 security does not depend on this obfuscation.
_PUBLIC_KEY_PARTS = (
    "fDeV9xX_",
    "iCL2Kv6O",
    "etruWCtZ",
    "s7ZcOwTlUVABeWwog_Q",
)
EMBEDDED_PUBLIC_KEY_B64 = "".join(_PUBLIC_KEY_PARTS)


class LicenseValidationError(ValueError):
    """Raised when an activation code is malformed or has an invalid signature."""


class LicenseStorageError(RuntimeError):
    """Raised when a valid license cannot be persisted safely."""


def _b64url_decode(value: str, *, field_name: str) -> bytes:
    try:
        encoded = value.encode("ascii")
    except UnicodeEncodeError as exc:
        raise LicenseValidationError(f"{field_name} 不是有效的 Base64URL") from exc
    padding = b"=" * (-len(encoded) % 4)
    try:
        return base64.b64decode(
            encoded + padding,
            altchars=b"-_",
            validate=True,
        )
    except (binascii.Error, ValueError) as exc:
        raise LicenseValidationError(f"{field_name} 不是有效的 Base64URL") from exc


def _load_public_key() -> Ed25519PublicKey:
    try:
        public_raw = _b64url_decode(
            EMBEDDED_PUBLIC_KEY_B64,
            field_name="embedded public key",
        )
    except LicenseValidationError as exc:
        raise RuntimeError("embedded Ed25519 public key is invalid") from exc
    if len(public_raw) != 32:
        raise RuntimeError("embedded Ed25519 public key must contain 32 bytes")
    return Ed25519PublicKey.from_public_bytes(public_raw)


_PUBLIC_KEY = _load_public_key()


def _normalize_license_key(license_key: str) -> str:
    if not isinstance(license_key, str):
        raise LicenseValidationError("激活码必须是字符串")
    normalized = license_key.strip()
    if not normalized or len(normalized) > MAX_LICENSE_CHARS:
        raise LicenseValidationError("激活码为空或长度异常")
    if "\n" in normalized or "\r" in normalized or "\x00" in normalized:
        raise LicenseValidationError("激活码包含非法控制字符")
    return normalized


def _verify_license_payload(license_key: str) -> dict[str, str]:
    normalized = _normalize_license_key(license_key)
    if not normalized.startswith(LICENSE_PREFIX):
        raise LicenseValidationError("激活码缺少 LPN- 前缀")
    body = normalized[len(LICENSE_PREFIX) :]
    if body.count(".") != 1:
        raise LicenseValidationError("激活码格式错误")
    payload_b64, signature_b64 = body.split(".", 1)
    if not payload_b64 or not signature_b64:
        raise LicenseValidationError("激活码载荷或签名为空")

    payload_bytes = _b64url_decode(payload_b64, field_name="payload")
    signature = _b64url_decode(signature_b64, field_name="signature")
    if len(signature) != 64:
        raise LicenseValidationError("Ed25519 签名长度必须为 64 字节")
    try:
        _PUBLIC_KEY.verify(signature, payload_bytes)
    except InvalidSignature as exc:
        raise LicenseValidationError("激活码签名无效") from exc

    try:
        payload: Any = json.loads(payload_bytes.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise LicenseValidationError("激活码载荷不是合法 JSON") from exc
    if not isinstance(payload, dict):
        raise LicenseValidationError("激活码载荷必须是 JSON 对象")
    if frozenset(payload) != REQUIRED_PAYLOAD_FIELDS:
        raise LicenseValidationError(
            "激活码载荷字段必须且只能包含 id、tier、issued"
        )
    if any(not isinstance(payload[field], str) for field in REQUIRED_PAYLOAD_FIELDS):
        raise LicenseValidationError("激活码载荷字段类型错误")

    license_id = payload["id"].strip()
    tier = payload["tier"]
    issued = payload["issued"]
    if not license_id or len(license_id) > 200:
        raise LicenseValidationError("激活码 license id 无效")
    if tier != "PRO":
        raise LicenseValidationError("激活码不是有效的 PRO 授权")
    try:
        date.fromisoformat(issued)
    except ValueError as exc:
        raise LicenseValidationError("激活码签发日期无效") from exc
    return {"id": license_id, "tier": tier, "issued": issued}


class LicenseManager:
    """Singleton manager for the device-wide offline license."""

    def __init__(self, license_path: Path | None = None) -> None:
        self.license_path = license_path or (DATA_DIR / LICENSE_FILE_NAME)
        self._lock = threading.RLock()
        self._last_invalid_fingerprint: str | None = None

    def verify_and_store(self, license_key: str) -> dict[str, str]:
        normalized = _normalize_license_key(license_key)
        payload = _verify_license_payload(normalized)
        with self._lock:
            self._write_license(normalized)
            self._last_invalid_fingerprint = None
        logger.info(
            "Activated LanPhotoNAS %s license id=%s issued=%s",
            payload["tier"],
            payload["id"],
            payload["issued"],
        )
        return dict(payload)

    def load_active_license(self) -> dict[str, str] | None:
        try:
            raw = self.license_path.read_text(encoding="utf-8").strip()
        except FileNotFoundError:
            return None
        except OSError as exc:
            logger.warning("Cannot read license file %s: %s", self.license_path, exc)
            return None
        try:
            return _verify_license_payload(raw)
        except LicenseValidationError as exc:
            fingerprint = hashlib.sha256(raw.encode("utf-8")).hexdigest()[:12]
            if fingerprint != self._last_invalid_fingerprint:
                logger.warning(
                    "Ignoring invalid persisted license file %s: %s",
                    self.license_path,
                    exc,
                )
                self._last_invalid_fingerprint = fingerprint
            return None

    async def get_license_status(
        self,
        session: AsyncSession | None = None,
    ) -> dict[str, Any]:
        active_license = await asyncio.to_thread(self.load_active_license)
        if session is None:
            async with AsyncSessionLocal() as owned_session:
                current_count = await self._count_media(owned_session)
        else:
            current_count = await self._count_media(session)
        return {
            "is_pro": active_license is not None,
            "license_id": active_license["id"] if active_license else None,
            "tier": "PRO" if active_license else "FREE",
            "trial_limit": TRIAL_LIMIT,
            "current_count": current_count,
        }

    @staticmethod
    async def _count_media(session: AsyncSession) -> int:
        return int(
            (
                await session.scalar(
                    select(func.count()).select_from(MediaItem)
                )
            )
            or 0
        )

    def _write_license(self, license_key: str) -> None:
        path = self.license_path
        try:
            path.parent.mkdir(parents=True, exist_ok=True)
            descriptor, temp_name = tempfile.mkstemp(
                prefix=f".{path.name}.",
                suffix=".tmp",
                dir=path.parent,
            )
            temp_path = Path(temp_name)
            try:
                with os.fdopen(descriptor, "w", encoding="utf-8", newline="\n") as fh:
                    fh.write(license_key)
                    fh.write("\n")
                    fh.flush()
                    os.fsync(fh.fileno())
                if os.name == "posix":
                    os.chmod(temp_path, 0o600)
                os.replace(temp_path, path)
            finally:
                temp_path.unlink(missing_ok=True)
        except OSError as exc:
            raise LicenseStorageError(f"无法保存授权文件：{exc}") from exc


license_manager = LicenseManager()


def verify_license_key(license_key: str) -> dict[str, str]:
    """Verify an activation code and persist it as the active offline license."""
    return license_manager.verify_and_store(license_key)


async def get_license_status(
    session: AsyncSession | None = None,
) -> dict[str, Any]:
    """Return the device-wide license state and global media usage."""
    return await license_manager.get_license_status(session=session)
