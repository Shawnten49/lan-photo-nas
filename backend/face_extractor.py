from __future__ import annotations

import math
import threading
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Iterable, Sequence

from .app_paths import get_resource_path


PREFERRED_PROVIDERS = (
    "CUDAExecutionProvider",
    "CoreMLExecutionProvider",
    "DmlExecutionProvider",
    "CPUExecutionProvider",
)
MIN_DETECTION_SCORE = 0.6
MIN_FACE_SIZE_RATIO = 0.03
EMBEDDING_SIZE = 512


class FaceExtractionError(RuntimeError):
    """Raised when image decoding or face extraction cannot be completed."""


@dataclass(frozen=True)
class ExtractedFace:
    bbox_x1: float
    bbox_y1: float
    bbox_x2: float
    bbox_y2: float
    det_score: float
    embedding: bytes


def select_onnx_providers(
    available_providers: Iterable[str] | None = None,
) -> list[str]:
    """Select deterministic cross-platform acceleration with CPU fallback."""
    if available_providers is None:
        try:
            import onnxruntime as ort

            available_providers = ort.get_available_providers()
        except ImportError as exc:
            raise FaceExtractionError(
                "onnxruntime is not installed for this platform"
            ) from exc

    available = set(available_providers)
    selected = [
        provider
        for provider in PREFERRED_PROVIDERS
        if provider in available
    ]
    if "CPUExecutionProvider" not in selected:
        selected.append("CPUExecutionProvider")
    return selected


class FaceExtractor:
    """Lazy InsightFace wrapper that is safe for Windows Unicode paths."""

    def __init__(
        self,
        *,
        model_name: str = "buffalo_l",
        model_root: Path | str | None = None,
        det_size: tuple[int, int] = (640, 640),
        providers: Sequence[str] | None = None,
        app: Any | None = None,
    ) -> None:
        self.model_name = model_name
        self.model_root = self._resolve_model_root(model_root)
        self.det_size = det_size
        self._providers = list(providers) if providers else None
        self._app = app
        self._model_lock = threading.Lock()
        self._inference_lock = threading.Lock()

    def _resolve_model_root(
        self,
        configured_root: Path | str | None,
    ) -> Path:
        if configured_root is not None:
            return Path(configured_root)
        bundled_root = get_resource_path("insightface_models")
        bundled_model = (
            bundled_root / "models" / self.model_name
        )
        if bundled_model.is_dir():
            return bundled_root
        return Path.home() / ".insightface"

    @property
    def providers(self) -> list[str]:
        if self._providers is None:
            self._providers = select_onnx_providers()
        return list(self._providers)

    def ensure_ready(self) -> None:
        """Load InsightFace once; call from a worker thread."""
        if self._app is not None:
            return
        with self._model_lock:
            if self._app is not None:
                return
            try:
                from insightface.app import FaceAnalysis
            except ImportError as exc:
                raise FaceExtractionError(
                    "insightface is not installed for this environment"
                ) from exc

            model_dir = self.model_root / "models" / self.model_name
            required_models = (
                "1k3d68.onnx",
                "2d106det.onnx",
                "det_10g.onnx",
                "genderage.onnx",
                "w600k_r50.onnx",
            )
            missing = [
                name
                for name in required_models
                if not (model_dir / name).is_file()
            ]
            if missing:
                raise FaceExtractionError(
                    f"InsightFace model {self.model_name} is incomplete; "
                    f"missing: {', '.join(missing)}"
                )

            try:
                app = FaceAnalysis(
                    name=self.model_name,
                    root=str(self.model_root),
                    providers=self.providers,
                )
                app.prepare(ctx_id=0, det_size=self.det_size)
            except Exception as exc:
                raise FaceExtractionError(
                    f"failed to initialize InsightFace: {exc}"
                ) from exc
            self._app = app

    def extract(self, image_path: Path | str) -> list[ExtractedFace]:
        """Extract filtered, normalized face records from one local thumbnail."""
        self.ensure_ready()
        image = self.read_image(image_path)
        image_height, image_width = image.shape[:2]
        if image_width <= 0 or image_height <= 0:
            raise FaceExtractionError("decoded image has invalid dimensions")

        assert self._app is not None
        try:
            # FaceAnalysis sessions are not guaranteed to be thread-safe.
            with self._inference_lock:
                raw_faces = self._app.get(image)
        except Exception as exc:
            raise FaceExtractionError(
                f"InsightFace inference failed: {exc}"
            ) from exc

        extracted: list[ExtractedFace] = []
        for face in raw_faces:
            det_score = float(getattr(face, "det_score", 0.0))
            if not math.isfinite(det_score) or det_score < MIN_DETECTION_SCORE:
                continue

            raw_bbox = getattr(face, "bbox", None)
            if raw_bbox is None or len(raw_bbox) != 4:
                continue
            x1, y1, x2, y2 = (float(value) for value in raw_bbox)
            x1 = min(max(x1, 0.0), float(image_width))
            y1 = min(max(y1, 0.0), float(image_height))
            x2 = min(max(x2, 0.0), float(image_width))
            y2 = min(max(y2, 0.0), float(image_height))
            box_width = x2 - x1
            box_height = y2 - y1
            if (
                box_width <= 0
                or box_height <= 0
                or box_width < image_width * MIN_FACE_SIZE_RATIO
                or box_height < image_height * MIN_FACE_SIZE_RATIO
            ):
                continue

            embedding_source = getattr(face, "normed_embedding", None)
            if embedding_source is None:
                embedding_source = getattr(face, "embedding", None)
            if embedding_source is None:
                continue
            embedding = self._normalize_embedding(embedding_source)
            extracted.append(
                ExtractedFace(
                    bbox_x1=x1 / image_width,
                    bbox_y1=y1 / image_height,
                    bbox_x2=x2 / image_width,
                    bbox_y2=y2 / image_height,
                    det_score=min(max(det_score, 0.0), 1.0),
                    embedding=embedding,
                )
            )
        return extracted

    @staticmethod
    def read_image(image_path: Path | str) -> Any:
        """Decode through np.fromfile so Windows Chinese paths remain valid."""
        path = Path(image_path)
        if not path.is_file():
            raise FaceExtractionError(f"thumbnail does not exist: {path}")

        try:
            import cv2
            import numpy as np
        except ImportError as exc:
            raise FaceExtractionError(
                "numpy and opencv-python-headless are required"
            ) from exc

        try:
            encoded = np.fromfile(str(path), dtype=np.uint8)
            image = cv2.imdecode(encoded, cv2.IMREAD_COLOR)
        except (OSError, ValueError, cv2.error) as exc:
            raise FaceExtractionError(
                f"cannot decode thumbnail {path.name}: {exc}"
            ) from exc
        if image is None:
            raise FaceExtractionError(
                f"OpenCV could not decode thumbnail: {path.name}"
            )
        return image

    @staticmethod
    def _normalize_embedding(value: Any) -> bytes:
        import numpy as np

        vector = np.asarray(value, dtype=np.float32).reshape(-1)
        if vector.size != EMBEDDING_SIZE:
            raise FaceExtractionError(
                f"expected {EMBEDDING_SIZE}-dimension embedding, "
                f"got {vector.size}"
            )
        norm = float(np.linalg.norm(vector))
        if not math.isfinite(norm) or norm <= 0:
            raise FaceExtractionError("face embedding has invalid norm")
        return np.ascontiguousarray(
            vector / norm,
            dtype=np.float32,
        ).tobytes()
