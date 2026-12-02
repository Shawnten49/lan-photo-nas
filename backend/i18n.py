from __future__ import annotations

import json
import locale
import threading
from pathlib import Path
from typing import Any

from .app_paths import get_resource_path, get_settings_path


SUPPORTED_LANGUAGES = {"zh", "en"}


def _system_language() -> str:
    language = (locale.getlocale()[0] or "").lower()
    return "zh" if language.startswith("zh") else "en"


class Translator:
    def __init__(self) -> None:
        self._lock = threading.RLock()
        self._catalogs = {
            language: self._load_catalog(language)
            for language in SUPPORTED_LANGUAGES
        }
        self._language = self._load_preference()

    @property
    def language(self) -> str:
        return self._language

    def set_language(self, language: str) -> None:
        normalized = language if language in SUPPORTED_LANGUAGES else "en"
        with self._lock:
            self._language = normalized
            self._save_preference(normalized)

    def get(self, key: str, **values: Any) -> str:
        catalog = self._catalogs.get(self._language, {})
        fallback = self._catalogs["en"]
        text = catalog.get(key) or fallback.get(key) or key
        for name, value in values.items():
            text = text.replace("{" + name + "}", str(value))
        return text

    def _load_catalog(self, language: str) -> dict[str, str]:
        path = get_resource_path(Path("shared") / "i18n" / f"{language}.json")
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            return {}
        if not isinstance(payload, dict):
            return {}
        return {
            str(key): str(value)
            for key, value in payload.items()
            if isinstance(value, str)
        }

    def _load_preference(self) -> str:
        path = get_settings_path()
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            return _system_language()
        language = str(payload.get("language") or "").lower()
        return language if language in SUPPORTED_LANGUAGES else _system_language()

    def _save_preference(self, language: str) -> None:
        path = get_settings_path()
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            payload = {}
        if not isinstance(payload, dict):
            payload = {}
        payload["language"] = language
        path.write_text(
            json.dumps(payload, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
