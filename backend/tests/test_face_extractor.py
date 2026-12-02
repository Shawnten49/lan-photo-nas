from __future__ import annotations

import math
import sqlite3
import tempfile
import unittest
from pathlib import Path

import cv2
import numpy as np

from backend.face_extractor import FaceExtractor, select_onnx_providers


class _FakeFace:
    def __init__(
        self,
        bbox: list[float],
        det_score: float,
        embedding: np.ndarray,
    ) -> None:
        self.bbox = np.asarray(bbox, dtype=np.float32)
        self.det_score = det_score
        self.normed_embedding = embedding


class _FakeFaceApp:
    def __init__(self, faces: list[_FakeFace]) -> None:
        self.faces = faces
        self.received_shape: tuple[int, ...] | None = None

    def get(self, image: np.ndarray) -> list[_FakeFace]:
        self.received_shape = image.shape
        return self.faces


class FaceExtractorTests(unittest.TestCase):
    def test_provider_priority_and_cpu_fallback(self) -> None:
        selected = select_onnx_providers(
            [
                "CPUExecutionProvider",
                "DmlExecutionProvider",
                "CUDAExecutionProvider",
            ]
        )
        self.assertEqual(
            selected,
            [
                "CUDAExecutionProvider",
                "DmlExecutionProvider",
                "CPUExecutionProvider",
            ],
        )

    def test_unicode_path_quality_filter_and_embedding_normalization(
        self,
    ) -> None:
        embedding = np.ones(512, dtype=np.float32)
        faces = [
            _FakeFace([10, 10, 20, 20], 0.95, embedding),
            _FakeFace([60, 60, 260, 260], 0.4, embedding),
            _FakeFace([300, 280, 560, 540], 0.91, embedding),
        ]
        fake_app = _FakeFaceApp(faces)
        extractor = FaceExtractor(
            providers=["CPUExecutionProvider"],
            app=fake_app,
        )

        with tempfile.TemporaryDirectory() as temporary_dir:
            image_path = Path(temporary_dir) / "中文缩略图.jpg"
            image = np.zeros((640, 640, 3), dtype=np.uint8)
            encoded, buffer = cv2.imencode(".jpg", image)
            self.assertTrue(encoded)
            image_path.write_bytes(buffer.tobytes())

            extracted = extractor.extract(image_path)

        self.assertEqual(fake_app.received_shape, (640, 640, 3))
        self.assertEqual(len(extracted), 1)
        face = extracted[0]
        self.assertAlmostEqual(face.bbox_x1, 300 / 640)
        self.assertAlmostEqual(face.bbox_y1, 280 / 640)
        self.assertAlmostEqual(face.bbox_x2, 560 / 640)
        self.assertAlmostEqual(face.bbox_y2, 540 / 640)
        self.assertAlmostEqual(face.det_score, 0.91)
        self.assertEqual(len(face.embedding), 512 * 4)

        vector = np.frombuffer(face.embedding, dtype=np.float32)
        self.assertTrue(
            math.isclose(float(np.linalg.norm(vector)), 1.0, rel_tol=1e-5)
        )


class FaceMigrationTests(unittest.TestCase):
    def test_sql_migration_creates_schema_and_preserves_rows(self) -> None:
        migration = (
            Path(__file__).resolve().parents[1]
            / "migrations"
            / "001_face_recognition.sql"
        ).read_text(encoding="utf-8")
        cluster_migration = (
            Path(__file__).resolve().parents[1]
            / "migrations"
            / "002_face_cluster_management.sql"
        ).read_text(encoding="utf-8")
        avatar_migration = (
            Path(__file__).resolve().parents[1]
            / "migrations"
            / "003_hd_face_avatars.sql"
        ).read_text(encoding="utf-8")

        connection = sqlite3.connect(":memory:")
        try:
            connection.executescript(
                """
                PRAGMA foreign_keys = ON;
                CREATE TABLE users (id INTEGER PRIMARY KEY);
                INSERT INTO users (id) VALUES (1);
                CREATE TABLE media_items (
                    id INTEGER PRIMARY KEY,
                    user_id INTEGER NOT NULL,
                    media_type VARCHAR(16) NOT NULL
                );
                INSERT INTO media_items (id, user_id, media_type)
                VALUES (10, 1, 'image');
                """
            )
            connection.executescript(migration)
            connection.executescript(cluster_migration)
            connection.executescript(avatar_migration)

            columns = {
                row[1]: row
                for row in connection.execute(
                    "PRAGMA table_info(media_items)"
                ).fetchall()
            }
            self.assertIn("face_scanned", columns)
            self.assertEqual(
                connection.execute(
                    "SELECT face_scanned FROM media_items WHERE id = 10"
                ).fetchone()[0],
                0,
            )
            table_names = {
                row[0]
                for row in connection.execute(
                    "SELECT name FROM sqlite_master WHERE type = 'table'"
                ).fetchall()
            }
            self.assertIn("face_clusters", table_names)
            self.assertIn("media_faces", table_names)
            face_columns = {
                row[1]
                for row in connection.execute(
                    "PRAGMA table_info(media_faces)"
                ).fetchall()
            }
            self.assertIn("is_ignored", face_columns)
            self.assertIn("avatar_path", face_columns)
            self.assertIn("is_hd_avatar", face_columns)

            connection.execute(
                "INSERT INTO face_clusters "
                "(id, user_id, name, face_count) "
                "VALUES (1, 1, '测试人物', 1)"
            )
            connection.execute(
                "INSERT INTO media_faces "
                "(id, media_id, cluster_id, bbox_x1, bbox_y1, "
                "bbox_x2, bbox_y2, det_score, embedding) "
                "VALUES (1, 10, 1, 0.1, 0.1, 0.5, 0.5, 0.9, X'00')"
            )
            connection.execute("DELETE FROM face_clusters WHERE id = 1")
            self.assertIsNone(
                connection.execute(
                    "SELECT cluster_id FROM media_faces WHERE id = 1"
                ).fetchone()[0]
            )
            self.assertEqual(
                connection.execute(
                    "SELECT is_ignored FROM media_faces WHERE id = 1"
                ).fetchone()[0],
                0,
            )
            connection.execute("DELETE FROM media_items WHERE id = 10")
            self.assertEqual(
                connection.execute(
                    "SELECT COUNT(*) FROM media_faces"
                ).fetchone()[0],
                0,
            )
        finally:
            connection.close()


if __name__ == "__main__":
    unittest.main()
