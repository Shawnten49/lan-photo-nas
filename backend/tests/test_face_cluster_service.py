from __future__ import annotations

import unittest
from datetime import datetime, timedelta

import numpy as np
from sqlalchemy import event, select
from sqlalchemy.ext.asyncio import (
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)

from backend.database import Base
from backend.face_cluster_service import FaceClusterService
from backend.models import FaceCluster, MediaFace, MediaItem, User


class FaceClusterServiceTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self) -> None:
        self.engine = create_async_engine(
            "sqlite+aiosqlite:///:memory:"
        )

        @event.listens_for(self.engine.sync_engine, "connect")
        def _foreign_keys(connection, _record) -> None:
            cursor = connection.cursor()
            cursor.execute("PRAGMA foreign_keys=ON")
            cursor.close()

        async with self.engine.begin() as connection:
            await connection.run_sync(Base.metadata.create_all)
        self.session_factory = async_sessionmaker(
            self.engine,
            expire_on_commit=False,
            autoflush=False,
        )
        self.session: AsyncSession = self.session_factory()
        self.user = User(
            username=f"user-{id(self)}",
            display_name="测试成员",
            password_hash="hash",
            is_admin=False,
        )
        self.session.add(self.user)
        await self.session.commit()
        self.service = FaceClusterService()

    async def asyncTearDown(self) -> None:
        await self.session.close()
        await self.engine.dispose()

    async def _add_face(
        self,
        *,
        index: int,
        vector: np.ndarray,
        cluster_id: int | None = None,
        det_score: float = 0.9,
        bbox: tuple[float, float, float, float] = (0.1, 0.1, 0.4, 0.4),
    ) -> MediaFace:
        media = MediaItem(
            user_id=self.user.id,
            file_hash=f"{index:064x}",
            file_name=f"image-{index}.jpg",
            media_type="image",
            taken_at=datetime(2026, 12, 2) + timedelta(minutes=index),
            width=1000,
            height=800,
            duration=0,
            storage_type="mac_local",
            disk_uuid=None,
            relative_path=f"user/202612/image-{index}.jpg",
            folder_name="202612",
            thumb_path=f"user/2026/{index:064x}.webp",
            file_size=1000 + index,
        )
        self.session.add(media)
        await self.session.flush()
        face = MediaFace(
            media_id=media.id,
            cluster_id=cluster_id,
            bbox_x1=bbox[0],
            bbox_y1=bbox[1],
            bbox_x2=bbox[2],
            bbox_y2=bbox[3],
            det_score=det_score,
            embedding=vector.astype(np.float32).tobytes(),
        )
        self.session.add(face)
        await self.session.flush()
        return face

    @staticmethod
    def _vector(first: float, second: float = 0.0) -> np.ndarray:
        vector = np.zeros(512, dtype=np.float32)
        vector[0] = first
        vector[1] = second
        return vector / np.linalg.norm(vector)

    async def test_incremental_match_updates_centroid_and_count(self) -> None:
        centroid = self._vector(1)
        cluster = FaceCluster(
            user_id=self.user.id,
            name="已有成员",
            centroid_embedding=centroid.tobytes(),
            face_count=1,
        )
        self.session.add(cluster)
        await self.session.flush()
        await self._add_face(
            index=1,
            vector=centroid,
            cluster_id=cluster.id,
        )
        new_face = await self._add_face(
            index=2,
            vector=self._vector(0.98, 0.12),
        )
        await self.session.commit()

        summary = await self.service.cluster_user(
            self.session,
            user_id=self.user.id,
        )

        await self.session.refresh(new_face)
        await self.session.refresh(cluster)
        self.assertEqual(summary["incremental_matches"], 1)
        self.assertEqual(summary["clusters_created"], 0)
        self.assertEqual(new_face.cluster_id, cluster.id)
        self.assertEqual(cluster.face_count, 2)
        centroid_vector = np.frombuffer(
            cluster.centroid_embedding,
            dtype=np.float32,
        )
        self.assertAlmostEqual(
            float(np.linalg.norm(centroid_vector)),
            1.0,
            places=5,
        )

    async def test_dbscan_creates_cluster_and_selects_best_cover(self) -> None:
        face_a = await self._add_face(
            index=10,
            vector=self._vector(1),
            det_score=0.80,
            bbox=(0.1, 0.1, 0.5, 0.5),
        )
        face_b = await self._add_face(
            index=11,
            vector=self._vector(0.99, 0.02),
            det_score=0.95,
            bbox=(0.2, 0.2, 0.8, 0.8),
        )
        await self.session.commit()

        summary = await self.service.cluster_user(
            self.session,
            user_id=self.user.id,
        )
        clusters = (
            await self.session.scalars(select(FaceCluster))
        ).all()

        self.assertEqual(summary["clusters_created"], 1)
        self.assertEqual(len(clusters), 1)
        self.assertEqual(clusters[0].face_count, 2)
        self.assertEqual(clusters[0].cover_face_id, face_b.id)
        await self.session.refresh(face_a)
        await self.session.refresh(face_b)
        self.assertEqual(face_a.cluster_id, clusters[0].id)
        self.assertEqual(face_b.cluster_id, clusters[0].id)

    async def test_merge_recalculates_target_and_deletes_sources(self) -> None:
        source = FaceCluster(
            user_id=self.user.id,
            name="来源",
            centroid_embedding=self._vector(1).tobytes(),
            face_count=1,
        )
        target = FaceCluster(
            user_id=self.user.id,
            name="目标",
            centroid_embedding=self._vector(0, 1).tobytes(),
            face_count=1,
        )
        self.session.add_all([source, target])
        await self.session.flush()
        source_face = await self._add_face(
            index=20,
            vector=self._vector(1),
            cluster_id=source.id,
        )
        target_face = await self._add_face(
            index=21,
            vector=self._vector(0, 1),
            cluster_id=target.id,
        )
        target.cover_face_id = target_face.id
        await self.session.commit()

        payload = await self.service.merge_clusters(
            self.session,
            current_user=self.user,
            source_cluster_ids=[source.id],
            target_cluster_id=target.id,
        )

        self.assertIsNone(
            await self.session.get(FaceCluster, source.id)
        )
        await self.session.refresh(source_face)
        await self.session.refresh(target)
        self.assertEqual(source_face.cluster_id, target.id)
        self.assertEqual(payload["face_count"], 2)
        self.assertEqual(target.face_count, 2)
        self.assertEqual(target.cover_face_id, target_face.id)

    async def test_ignore_and_new_cluster_detach(self) -> None:
        cluster = FaceCluster(
            user_id=self.user.id,
            name="三人",
            centroid_embedding=self._vector(1).tobytes(),
            face_count=3,
        )
        self.session.add(cluster)
        await self.session.flush()
        faces = [
            await self._add_face(
                index=30 + index,
                vector=self._vector(1, index * 0.01),
                cluster_id=cluster.id,
            )
            for index in range(3)
        ]
        cluster.cover_face_id = faces[0].id
        await self.session.commit()

        ignored = await self.service.detach_faces(
            self.session,
            current_user=self.user,
            cluster_id=cluster.id,
            face_ids=[faces[0].id],
            action="ignore",
        )
        await self.session.refresh(faces[0])
        self.assertTrue(faces[0].is_ignored)
        self.assertIsNone(faces[0].cluster_id)
        self.assertEqual(ignored["affected_faces"], 1)

        detached = await self.service.detach_faces(
            self.session,
            current_user=self.user,
            cluster_id=cluster.id,
            face_ids=[faces[1].id],
            action="new_cluster",
        )
        await self.session.refresh(faces[1])
        self.assertIsNotNone(detached["new_cluster"])
        self.assertEqual(
            faces[1].cluster_id,
            detached["new_cluster"]["id"],
        )
        await self.session.refresh(cluster)
        self.assertEqual(cluster.face_count, 1)


if __name__ == "__main__":
    unittest.main()
