from __future__ import annotations

import asyncio
import logging
import math
import time
from collections.abc import Iterable
from pathlib import Path
from typing import Any, Literal

from sqlalchemy import delete, func, select, update
from sqlalchemy.ext.asyncio import AsyncSession

from .config import PICTURES_DIR
from .face_extractor import EMBEDDING_SIZE
from .models import (
    FaceCluster,
    MediaFace,
    MediaItem,
    StorageDisk,
    User,
    utc_now_naive,
)


logger = logging.getLogger(__name__)

INCREMENTAL_SIMILARITY_THRESHOLD = 0.50
DBSCAN_EPS = 0.45
DBSCAN_MIN_SAMPLES = 2


class FaceClusterError(Exception):
    def __init__(self, message: str, status_code: int = 400) -> None:
        super().__init__(message)
        self.message = message
        self.status_code = status_code


class FaceClusterService:
    """User-isolated incremental matching and manual cluster management."""

    def __init__(self) -> None:
        self._locks: dict[int, asyncio.Lock] = {}

    def lock_for(self, user_id: int) -> asyncio.Lock:
        lock = self._locks.get(user_id)
        if lock is None:
            lock = asyncio.Lock()
            self._locks[user_id] = lock
        return lock

    async def cluster_user(
        self,
        session: AsyncSession,
        *,
        user_id: int,
    ) -> dict[str, Any]:
        started = time.perf_counter()
        async with self.lock_for(user_id):
            try:
                incremental_matches = await self._match_unassigned_faces(
                    session,
                    user_id=user_id,
                )
                await session.flush()
                (
                    created_clusters,
                    dbscan_faces,
                ) = await self._create_dbscan_clusters(
                    session,
                    user_id=user_id,
                )
                await session.flush()
                remaining = int(
                    (
                        await session.scalar(
                            select(func.count())
                            .select_from(MediaFace)
                            .join(
                                MediaItem,
                                MediaItem.id == MediaFace.media_id,
                            )
                            .where(
                                MediaItem.user_id == user_id,
                                MediaFace.cluster_id.is_(None),
                                MediaFace.is_ignored.is_(False),
                            )
                        )
                    )
                    or 0
                )
                await session.commit()
            except Exception:
                await session.rollback()
                raise

        return {
            "user_id": user_id,
            "incremental_matches": incremental_matches,
            "clusters_created": created_clusters,
            "dbscan_faces": dbscan_faces,
            "remaining_unclustered": remaining,
            "duration_ms": round((time.perf_counter() - started) * 1000, 2),
        }

    async def _match_unassigned_faces(
        self,
        session: AsyncSession,
        *,
        user_id: int,
    ) -> int:
        import numpy as np

        clusters = (
            await session.scalars(
                select(FaceCluster)
                .where(FaceCluster.user_id == user_id)
                .order_by(FaceCluster.id)
            )
        ).all()
        cluster_vectors = {
            cluster.id: vector
            for cluster in clusters
            if (
                vector := self._decode_embedding(
                    cluster.centroid_embedding
                )
            )
            is not None
        }
        if not cluster_vectors:
            return 0

        faces = (
            await session.scalars(
                select(MediaFace)
                .join(MediaItem, MediaItem.id == MediaFace.media_id)
                .where(
                    MediaItem.user_id == user_id,
                    MediaFace.cluster_id.is_(None),
                    MediaFace.is_ignored.is_(False),
                )
                .order_by(MediaFace.id)
            )
        ).all()
        clusters_by_id = {cluster.id: cluster for cluster in clusters}
        matched = 0
        for face in faces:
            vector = self._decode_embedding(face.embedding)
            if vector is None:
                continue

            best_cluster_id: int | None = None
            best_similarity = -1.0
            for cluster_id, centroid in cluster_vectors.items():
                similarity = float(np.dot(vector, centroid))
                if similarity > best_similarity:
                    best_similarity = similarity
                    best_cluster_id = cluster_id
            if (
                best_cluster_id is None
                or best_similarity < INCREMENTAL_SIMILARITY_THRESHOLD
            ):
                continue

            cluster = clusters_by_id[best_cluster_id]
            existing_count = max(cluster.face_count, 1)
            updated = self._normalize(
                cluster_vectors[best_cluster_id] * existing_count + vector
            )
            if updated is None:
                continue
            cluster_vectors[best_cluster_id] = updated
            cluster.centroid_embedding = updated.tobytes()
            cluster.face_count = existing_count + 1
            face.cluster_id = cluster.id
            matched += 1
        return matched

    async def _create_dbscan_clusters(
        self,
        session: AsyncSession,
        *,
        user_id: int,
    ) -> tuple[int, int]:
        import numpy as np

        faces = (
            await session.scalars(
                select(MediaFace)
                .join(MediaItem, MediaItem.id == MediaFace.media_id)
                .where(
                    MediaItem.user_id == user_id,
                    MediaFace.cluster_id.is_(None),
                    MediaFace.is_ignored.is_(False),
                )
                .order_by(MediaFace.id)
            )
        ).all()

        valid_faces: list[MediaFace] = []
        vectors: list[np.ndarray] = []
        for face in faces:
            vector = self._decode_embedding(face.embedding)
            if vector is not None:
                valid_faces.append(face)
                vectors.append(vector)
        if len(valid_faces) < DBSCAN_MIN_SAMPLES:
            return 0, 0

        from sklearn.cluster import DBSCAN

        matrix = np.ascontiguousarray(
            np.vstack(vectors),
            dtype=np.float32,
        )
        labels = await asyncio.to_thread(
            self._run_dbscan,
            matrix,
        )
        media_sizes = await self._media_sizes(
            session,
            {face.media_id for face in valid_faces},
            user_id,
        )

        groups: dict[int, list[MediaFace]] = {}
        group_vectors: dict[int, list[np.ndarray]] = {}
        for face, vector, label in zip(
            valid_faces,
            vectors,
            labels,
            strict=True,
        ):
            normalized_label = int(label)
            if normalized_label < 0:
                continue
            groups.setdefault(normalized_label, []).append(face)
            group_vectors.setdefault(normalized_label, []).append(vector)

        created = 0
        clustered_faces = 0
        for label in sorted(groups):
            group = groups[label]
            if len(group) < DBSCAN_MIN_SAMPLES:
                continue
            centroid = self._centroid(group_vectors[label])
            if centroid is None:
                continue
            cover = self._best_cover_face(group, media_sizes)
            cluster = FaceCluster(
                user_id=user_id,
                name="未命名人物",
                cover_face_id=cover.id if cover is not None else None,
                centroid_embedding=centroid.tobytes(),
                face_count=len(group),
                is_hidden=False,
                created_at=utc_now_naive(),
            )
            session.add(cluster)
            await session.flush()
            for face in group:
                face.cluster_id = cluster.id
                face.is_ignored = False
            created += 1
            clustered_faces += len(group)
        return created, clustered_faces

    async def list_clusters(
        self,
        session: AsyncSession,
        *,
        user_id: int,
        include_hidden: bool,
    ) -> list[dict[str, Any]]:
        query = select(FaceCluster).where(FaceCluster.user_id == user_id)
        if not include_hidden:
            query = query.where(FaceCluster.is_hidden.is_(False))
        clusters = (
            await session.scalars(
                query.order_by(
                    FaceCluster.face_count.desc(),
                    FaceCluster.created_at.desc(),
                    FaceCluster.id.desc(),
                )
            )
        ).all()
        return [
            await self._cluster_payload(session, cluster)
            for cluster in clusters
        ]

    async def list_cluster_media(
        self,
        session: AsyncSession,
        *,
        current_user: User,
        cluster_id: int,
        page: int,
        page_size: int,
    ) -> dict[str, Any]:
        cluster = await self._require_cluster(
            session,
            current_user=current_user,
            cluster_id=cluster_id,
        )
        count_query = (
            select(func.count(func.distinct(MediaFace.media_id)))
            .select_from(MediaFace)
            .join(MediaItem, MediaItem.id == MediaFace.media_id)
            .where(
                MediaFace.cluster_id == cluster.id,
                MediaItem.user_id == cluster.user_id,
            )
        )
        total = int((await session.scalar(count_query)) or 0)
        items = (
            await session.scalars(
                select(MediaItem)
                .join(MediaFace, MediaFace.media_id == MediaItem.id)
                .where(
                    MediaFace.cluster_id == cluster.id,
                    MediaItem.user_id == cluster.user_id,
                )
                .distinct()
                .order_by(MediaItem.taken_at.desc(), MediaItem.id.desc())
                .offset((page - 1) * page_size)
                .limit(page_size)
            )
        ).all()
        owner = await session.get(User, cluster.user_id)
        if owner is None:
            raise FaceClusterError("media_owner_not_found", 500)

        media_ids = [item.id for item in items]
        cluster_faces = (
            await session.scalars(
                select(MediaFace)
                .where(
                    MediaFace.cluster_id == cluster.id,
                    MediaFace.media_id.in_(media_ids),
                )
                .order_by(MediaFace.id)
            )
        ).all()
        faces_by_media: dict[int, list[MediaFace]] = {}
        for face in cluster_faces:
            faces_by_media.setdefault(face.media_id, []).append(face)

        disk_ids = {
            item.disk_uuid
            for item in items
            if item.disk_uuid is not None
        }
        disks = {
            disk.disk_uuid: disk
            for disk in (
                await session.scalars(
                    select(StorageDisk).where(
                        StorageDisk.disk_uuid.in_(disk_ids)
                    )
                )
            ).all()
        }
        return {
            "cluster_id": cluster.id,
            "total": total,
            "page": page,
            "page_size": page_size,
            "total_pages": math.ceil(total / page_size) if total else 0,
            "items": [
                {
                    "id": item.id,
                    "user_id": item.user_id,
                    "username": owner.username,
                    "display_name": owner.display_name,
                    "file_hash": item.file_hash,
                    "file_name": item.file_name,
                    "media_type": item.media_type,
                    "storage_type": item.storage_type,
                    "disk_uuid": item.disk_uuid,
                    "relative_path": item.relative_path,
                    "folder_name": item.folder_name,
                    "thumb_path": item.thumb_path,
                    "thumb_url": f"/api/media/thumbnail/{item.id}",
                    "raw_url": f"/api/media/raw/{item.id}",
                    "taken_at": item.taken_at,
                    "width": item.width,
                    "height": item.height,
                    "duration": item.duration,
                    "file_size": item.file_size,
                    "created_at": item.created_at,
                    "disk_name": (
                        disks[item.disk_uuid].disk_name
                        if item.disk_uuid in disks
                        else None
                    ),
                    "is_online": self._media_online(item, disks),
                    "is_available": self._media_available(item, disks),
                    "face_ids": [
                        face.id
                        for face in faces_by_media.get(item.id, [])
                    ],
                    "faces": [
                        {
                            "id": face.id,
                            "bbox_x1": face.bbox_x1,
                            "bbox_y1": face.bbox_y1,
                            "bbox_x2": face.bbox_x2,
                            "bbox_y2": face.bbox_y2,
                            "det_score": face.det_score,
                        }
                        for face in faces_by_media.get(item.id, [])
                    ],
                }
                for item in items
            ],
        }

    @staticmethod
    def _media_online(
        media: MediaItem,
        disks: dict[str, StorageDisk],
    ) -> bool:
        if media.storage_type == "mac_local":
            return True
        disk = disks.get(media.disk_uuid) if media.disk_uuid else None
        return bool(disk and disk.is_online)

    @staticmethod
    def _media_available(
        media: MediaItem,
        disks: dict[str, StorageDisk],
    ) -> bool:
        disk = disks.get(media.disk_uuid) if media.disk_uuid else None
        if media.storage_type == "external_disk":
            if disk is None or not disk.is_online or not disk.mount_path:
                return False
            root = Path(disk.mount_path)
        else:
            root = PICTURES_DIR
        try:
            root_resolved = root.resolve()
            candidate = (root_resolved / media.relative_path).resolve()
            candidate.relative_to(root_resolved)
            return candidate.is_file()
        except (OSError, ValueError):
            return False

    async def update_cluster(
        self,
        session: AsyncSession,
        *,
        current_user: User,
        cluster_id: int,
        name: str | None,
        cover_face_id: int | None,
        is_hidden: bool | None,
    ) -> dict[str, Any]:
        cluster = await self._require_cluster(
            session,
            current_user=current_user,
            cluster_id=cluster_id,
        )
        async with self.lock_for(cluster.user_id):
            try:
                cluster = await session.get(FaceCluster, cluster_id)
                if cluster is None:
                    raise FaceClusterError("cluster_not_found", 404)
                if name is not None:
                    cluster.name = name.strip()
                if cover_face_id is not None:
                    cover = await session.get(MediaFace, cover_face_id)
                    if cover is None or cover.cluster_id != cluster.id:
                        raise FaceClusterError(
                            "cover_face_must_belong_to_cluster",
                            422,
                        )
                    cluster.cover_face_id = cover.id
                if is_hidden is not None:
                    cluster.is_hidden = is_hidden
                await session.commit()
            except Exception:
                await session.rollback()
                raise
        return await self._cluster_payload(session, cluster)

    async def merge_clusters(
        self,
        session: AsyncSession,
        *,
        current_user: User,
        source_cluster_ids: list[int],
        target_cluster_id: int,
    ) -> dict[str, Any]:
        target = await self._require_cluster(
            session,
            current_user=current_user,
            cluster_id=target_cluster_id,
        )
        source_ids = sorted(
            set(source_cluster_ids) - {target_cluster_id}
        )
        if not source_ids:
            raise FaceClusterError(
                "at_least_one_source_cluster_required",
                422,
            )

        async with self.lock_for(target.user_id):
            try:
                target = await session.get(FaceCluster, target_cluster_id)
                sources = (
                    await session.scalars(
                        select(FaceCluster).where(
                            FaceCluster.id.in_(source_ids)
                        )
                    )
                ).all()
                if target is None or len(sources) != len(source_ids):
                    raise FaceClusterError("source_cluster_not_found", 404)
                if any(
                    cluster.user_id != target.user_id
                    for cluster in sources
                ):
                    raise FaceClusterError(
                        "cannot_merge_clusters_from_different_users",
                        422,
                    )

                await session.execute(
                    update(MediaFace)
                    .where(MediaFace.cluster_id.in_(source_ids))
                    .values(cluster_id=target.id)
                )
                await session.execute(
                    delete(FaceCluster).where(
                        FaceCluster.id.in_(source_ids)
                    )
                )
                await session.flush()
                await self._recalculate_cluster(
                    session,
                    target,
                    preserve_existing_cover=True,
                )
                await session.commit()
            except Exception:
                await session.rollback()
                raise
        return await self._cluster_payload(session, target)

    async def detach_faces(
        self,
        session: AsyncSession,
        *,
        current_user: User,
        cluster_id: int,
        face_ids: list[int],
        action: Literal["new_cluster", "ignore"],
    ) -> dict[str, Any]:
        cluster = await self._require_cluster(
            session,
            current_user=current_user,
            cluster_id=cluster_id,
        )
        unique_face_ids = sorted(set(face_ids))

        async with self.lock_for(cluster.user_id):
            try:
                cluster = await session.get(FaceCluster, cluster_id)
                if cluster is None:
                    raise FaceClusterError("cluster_not_found", 404)
                faces = (
                    await session.scalars(
                        select(MediaFace)
                        .join(
                            MediaItem,
                            MediaItem.id == MediaFace.media_id,
                        )
                        .where(
                            MediaFace.id.in_(unique_face_ids),
                            MediaFace.cluster_id == cluster.id,
                            MediaItem.user_id == cluster.user_id,
                        )
                    )
                ).all()
                if len(faces) != len(unique_face_ids):
                    raise FaceClusterError(
                        "one_or_more_faces_do_not_belong_to_cluster",
                        422,
                    )

                new_cluster: FaceCluster | None = None
                if action == "new_cluster":
                    vectors = [
                        vector
                        for face in faces
                        if (
                            vector := self._decode_embedding(face.embedding)
                        )
                        is not None
                    ]
                    centroid = self._centroid(vectors)
                    if centroid is None:
                        raise FaceClusterError(
                            "detached_faces_have_no_valid_embedding",
                            422,
                        )
                    sizes = await self._media_sizes(
                        session,
                        {face.media_id for face in faces},
                        cluster.user_id,
                    )
                    cover = self._best_cover_face(faces, sizes)
                    new_cluster = FaceCluster(
                        user_id=cluster.user_id,
                        name="未命名人物",
                        cover_face_id=(
                            cover.id if cover is not None else None
                        ),
                        centroid_embedding=centroid.tobytes(),
                        face_count=len(faces),
                        is_hidden=False,
                        created_at=utc_now_naive(),
                    )
                    session.add(new_cluster)
                    await session.flush()
                    for face in faces:
                        face.cluster_id = new_cluster.id
                        face.is_ignored = False
                else:
                    for face in faces:
                        face.cluster_id = None
                        face.is_ignored = True

                await session.flush()
                original_exists = await self._recalculate_cluster(
                    session,
                    cluster,
                    preserve_existing_cover=False,
                )
                await session.commit()
            except Exception:
                await session.rollback()
                raise

        original_payload = (
            await self._cluster_payload(session, cluster)
            if original_exists
            else None
        )
        new_payload = (
            await self._cluster_payload(session, new_cluster)
            if new_cluster is not None
            else None
        )
        return {
            "action": action,
            "affected_faces": len(faces),
            "original_cluster": original_payload,
            "new_cluster": new_payload,
        }

    async def _recalculate_cluster(
        self,
        session: AsyncSession,
        cluster: FaceCluster,
        *,
        preserve_existing_cover: bool,
    ) -> bool:
        faces = (
            await session.scalars(
                select(MediaFace).where(
                    MediaFace.cluster_id == cluster.id
                )
            )
        ).all()
        if not faces:
            await session.delete(cluster)
            await session.flush()
            return False

        vectors = [
            vector
            for face in faces
            if (vector := self._decode_embedding(face.embedding)) is not None
        ]
        centroid = self._centroid(vectors)
        cluster.centroid_embedding = (
            centroid.tobytes() if centroid is not None else None
        )
        cluster.face_count = len(faces)

        cover_is_valid = (
            preserve_existing_cover
            and cluster.cover_face_id is not None
            and any(
                face.id == cluster.cover_face_id for face in faces
            )
        )
        if not cover_is_valid:
            sizes = await self._media_sizes(
                session,
                {face.media_id for face in faces},
                cluster.user_id,
            )
            cover = self._best_cover_face(faces, sizes)
            cluster.cover_face_id = cover.id if cover is not None else None
        return True

    async def _cluster_payload(
        self,
        session: AsyncSession,
        cluster: FaceCluster,
    ) -> dict[str, Any]:
        cover: MediaFace | None = None
        if cluster.cover_face_id is not None:
            cover = await session.get(MediaFace, cluster.cover_face_id)
            if cover is not None and cover.cluster_id != cluster.id:
                cover = None
        if cover is None:
            faces = (
                await session.scalars(
                    select(MediaFace)
                    .join(
                        MediaItem,
                        MediaItem.id == MediaFace.media_id,
                    )
                    .where(
                        MediaFace.cluster_id == cluster.id,
                        MediaItem.user_id == cluster.user_id,
                    )
                )
            ).all()
            sizes = await self._media_sizes(
                session,
                {face.media_id for face in faces},
                cluster.user_id,
            )
            cover = self._best_cover_face(faces, sizes)

        media = (
            await session.get(MediaItem, cover.media_id)
            if cover is not None
            else None
        )
        return {
            "id": cluster.id,
            "user_id": cluster.user_id,
            "name": cluster.name,
            "cover_face_id": cover.id if cover is not None else None,
            "face_count": cluster.face_count,
            "is_hidden": cluster.is_hidden,
            "created_at": cluster.created_at,
            "cover_thumb_path": media.thumb_path if media else None,
            "cover_thumb_url": (
                f"/api/media/thumbnail/{media.id}" if media else None
            ),
            "cover_width": media.width if media else None,
            "cover_height": media.height if media else None,
            "avatar_path": (
                cover.avatar_path
                if cover is not None and cover.avatar_path
                else None
            ),
            "avatar_url": (
                f"/api/faces/avatars/{cover.id}"
                if cover is not None and cover.avatar_path
                else None
            ),
            "is_hd_avatar": bool(
                cover is not None and cover.is_hd_avatar
            ),
            "bbox_x1": cover.bbox_x1 if cover is not None else None,
            "bbox_y1": cover.bbox_y1 if cover is not None else None,
            "bbox_x2": cover.bbox_x2 if cover is not None else None,
            "bbox_y2": cover.bbox_y2 if cover is not None else None,
        }

    async def _media_sizes(
        self,
        session: AsyncSession,
        media_ids: Iterable[int],
        user_id: int,
    ) -> dict[int, tuple[int, int]]:
        ids = list({media_id for media_id in media_ids if media_id > 0})
        if not ids:
            return {}
        rows = (
            await session.execute(
                select(
                    MediaItem.id,
                    MediaItem.width,
                    MediaItem.height,
                ).where(
                    MediaItem.user_id == user_id,
                    MediaItem.id.in_(ids),
                )
            )
        ).all()
        return {
            media_id: (width, height)
            for media_id, width, height in rows
        }

    @staticmethod
    def _best_cover_face(
        faces: Iterable[MediaFace],
        media_sizes: dict[int, tuple[int, int]],
    ) -> MediaFace | None:
        candidates = list(faces)
        if not candidates:
            return None

        def rank(face: MediaFace) -> tuple[float, float]:
            width, height = media_sizes.get(face.media_id, (0, 0))
            pixel_area = (
                max(0.0, face.bbox_x2 - face.bbox_x1)
                * max(0.0, face.bbox_y2 - face.bbox_y1)
                * max(width, 0)
                * max(height, 0)
            )
            return float(face.det_score), pixel_area

        return max(candidates, key=rank)

    @staticmethod
    def _decode_embedding(value: bytes | None) -> np.ndarray | None:
        import numpy as np

        if not value:
            return None
        try:
            vector = np.frombuffer(value, dtype=np.float32)
        except (TypeError, ValueError):
            return None
        if vector.size != EMBEDDING_SIZE:
            return None
        return FaceClusterService._normalize(vector)

    @staticmethod
    def _normalize(vector: np.ndarray) -> np.ndarray | None:
        import numpy as np

        normalized = np.asarray(vector, dtype=np.float32).reshape(-1)
        norm = float(np.linalg.norm(normalized))
        if not math.isfinite(norm) or norm <= 0:
            return None
        return np.ascontiguousarray(
            normalized / norm,
            dtype=np.float32,
        )

    @staticmethod
    def _centroid(vectors: Iterable[np.ndarray]) -> np.ndarray | None:
        import numpy as np

        values = list(vectors)
        if not values:
            return None
        return FaceClusterService._normalize(np.mean(values, axis=0))

    @staticmethod
    def _run_dbscan(matrix: np.ndarray) -> np.ndarray:
        import numpy as np
        from sklearn.cluster import DBSCAN

        labels = DBSCAN(
            eps=DBSCAN_EPS,
            min_samples=DBSCAN_MIN_SAMPLES,
            metric="cosine",
        ).fit_predict(matrix)
        return np.asarray(labels, dtype=np.int32)

    async def _require_cluster(
        self,
        session: AsyncSession,
        *,
        current_user: User,
        cluster_id: int,
    ) -> FaceCluster:
        cluster = await session.get(FaceCluster, cluster_id)
        if cluster is None or (
            not current_user.is_admin
            and cluster.user_id != current_user.id
        ):
            raise FaceClusterError("cluster_not_found", 404)
        return cluster
