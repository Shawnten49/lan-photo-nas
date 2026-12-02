from __future__ import annotations

import importlib
import sys


AI_FACE_DISABLED_MESSAGE = "当前打包版本未集成 AI 人脸识别模块"


def detect_ai_face_enabled() -> bool:
    """Return whether full local AI face recognition is available.

    Frozen desktop builds intentionally omit InsightFace, ONNX Runtime,
    scikit-learn and the buffalo_l models. Source deployments keep the full
    feature set when all runtime packages can be imported.
    """
    if getattr(sys, "frozen", False):
        return False
    try:
        importlib.import_module("insightface")
        importlib.import_module("onnxruntime")
    except (ImportError, OSError, RuntimeError):
        return False
    return True


AI_FACE_ENABLED = detect_ai_face_enabled()


def face_disabled_payload() -> dict[str, object]:
    return {
        "code": 400,
        "msg": AI_FACE_DISABLED_MESSAGE,
        "face_recognition": False,
    }
