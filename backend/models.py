from __future__ import annotations

from datetime import date, datetime, timezone
from typing import Optional

from sqlalchemy import (
    BigInteger,
    Boolean,
    CheckConstraint,
    Date,
    DateTime,
    Float,
    ForeignKey,
    Index,
    Integer,
    LargeBinary,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy.orm import Mapped, mapped_column

from .database import Base


def utc_now_naive() -> datetime:
    """Return UTC without tzinfo because SQLite does not preserve offsets."""
    return datetime.now(timezone.utc).replace(tzinfo=None)


class MediaItem(Base):
    __tablename__ = "media_items"
    __table_args__ = (
        CheckConstraint(
            "media_type IN ('image', 'video')",
            name="ck_media_items_media_type",
        ),
        CheckConstraint(
            "storage_type IN ('mac_local', 'external_disk')",
            name="ck_media_items_storage_type",
        ),
        Index("ix_media_items_taken_at_desc", "taken_at"),
        Index("ix_media_items_storage", "storage_type", "disk_uuid"),
        Index("ix_media_items_folder_name", "folder_name"),
        Index("ix_media_items_user_taken", "user_id", "taken_at"),
        Index("ix_media_items_face_scanned", "face_scanned"),
        Index(
            "ix_media_items_face_pending",
            "user_id",
            "media_type",
            "face_scanned",
            "id",
        ),
        UniqueConstraint("user_id", "file_hash", name="uq_media_user_hash"),
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    user_id: Mapped[int] = mapped_column(
        Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    file_hash: Mapped[str] = mapped_column(
        String(64), nullable=False, index=True
    )
    file_name: Mapped[str] = mapped_column(String(512), nullable=False)
    media_type: Mapped[str] = mapped_column(String(16), nullable=False)
    taken_at: Mapped[datetime] = mapped_column(DateTime, nullable=False)
    width: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    height: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    duration: Mapped[float] = mapped_column(Float, nullable=False, default=0.0)
    storage_type: Mapped[str] = mapped_column(
        String(32), nullable=False, default="mac_local"
    )
    disk_uuid: Mapped[Optional[str]] = mapped_column(
        String(36),
        ForeignKey("storage_disks.disk_uuid", ondelete="SET NULL"),
        nullable=True,
    )
    relative_path: Mapped[str] = mapped_column(Text, nullable=False)
    folder_name: Mapped[str] = mapped_column(String(255), nullable=False)
    thumb_path: Mapped[str] = mapped_column(Text, nullable=False)
    file_size: Mapped[int] = mapped_column(BigInteger, nullable=False)
    face_scanned: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=False, server_default="0"
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime, nullable=False, default=utc_now_naive
    )


class FaceCluster(Base):
    __tablename__ = "face_clusters"
    __table_args__ = (
        CheckConstraint(
            "face_count >= 0",
            name="ck_face_clusters_face_count",
        ),
        Index("ix_face_clusters_user", "user_id"),
        Index("ix_face_clusters_user_hidden", "user_id", "is_hidden"),
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    user_id: Mapped[int] = mapped_column(
        Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    name: Mapped[str] = mapped_column(
        String(128), nullable=False, default="未命名人物"
    )
    cover_face_id: Mapped[Optional[int]] = mapped_column(Integer, nullable=True)
    centroid_embedding: Mapped[Optional[bytes]] = mapped_column(
        LargeBinary(length=2048), nullable=True
    )
    face_count: Mapped[int] = mapped_column(
        Integer, nullable=False, default=0, server_default="0"
    )
    is_hidden: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=False, server_default="0"
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime, nullable=False, default=utc_now_naive
    )


class MediaFace(Base):
    __tablename__ = "media_faces"
    __table_args__ = (
        CheckConstraint(
            "bbox_x1 >= 0.0 AND bbox_x1 <= 1.0",
            name="ck_media_faces_bbox_x1",
        ),
        CheckConstraint(
            "bbox_y1 >= 0.0 AND bbox_y1 <= 1.0",
            name="ck_media_faces_bbox_y1",
        ),
        CheckConstraint(
            "bbox_x2 >= 0.0 AND bbox_x2 <= 1.0",
            name="ck_media_faces_bbox_x2",
        ),
        CheckConstraint(
            "bbox_y2 >= 0.0 AND bbox_y2 <= 1.0",
            name="ck_media_faces_bbox_y2",
        ),
        CheckConstraint(
            "bbox_x2 > bbox_x1 AND bbox_y2 > bbox_y1",
            name="ck_media_faces_bbox_order",
        ),
        CheckConstraint(
            "det_score >= 0.0 AND det_score <= 1.0",
            name="ck_media_faces_det_score",
        ),
        Index("ix_media_faces_media", "media_id"),
        Index("ix_media_faces_cluster", "cluster_id"),
        Index(
            "ix_media_faces_unassigned",
            "cluster_id",
            "is_ignored",
            "media_id",
        ),
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    media_id: Mapped[int] = mapped_column(
        Integer,
        ForeignKey("media_items.id", ondelete="CASCADE"),
        nullable=False,
    )
    cluster_id: Mapped[Optional[int]] = mapped_column(
        Integer,
        ForeignKey("face_clusters.id", ondelete="SET NULL"),
        nullable=True,
    )
    bbox_x1: Mapped[float] = mapped_column(Float, nullable=False)
    bbox_y1: Mapped[float] = mapped_column(Float, nullable=False)
    bbox_x2: Mapped[float] = mapped_column(Float, nullable=False)
    bbox_y2: Mapped[float] = mapped_column(Float, nullable=False)
    det_score: Mapped[float] = mapped_column(Float, nullable=False)
    embedding: Mapped[bytes] = mapped_column(
        LargeBinary(length=2048), nullable=False
    )
    avatar_path: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    is_hd_avatar: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=False, server_default="0"
    )
    is_ignored: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=False, server_default="0"
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime, nullable=False, default=utc_now_naive
    )


class StorageDisk(Base):
    __tablename__ = "storage_disks"

    disk_uuid: Mapped[str] = mapped_column(String(36), primary_key=True)
    disk_name: Mapped[str] = mapped_column(String(255), nullable=False)
    mount_path: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    is_online: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=False
    )
    last_seen_at: Mapped[Optional[datetime]] = mapped_column(
        DateTime, nullable=True
    )


class UploadTask(Base):
    __tablename__ = "upload_tasks"
    __table_args__ = (
        CheckConstraint(
            "status IN ('uploading', 'merging', 'completed', 'failed')",
            name="ck_upload_tasks_status",
        ),
        Index("ix_upload_tasks_hash_status", "file_hash", "status"),
        Index("ix_upload_tasks_user_hash", "user_id", "file_hash"),
    )

    task_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    user_id: Mapped[int] = mapped_column(
        Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    file_hash: Mapped[str] = mapped_column(String(64), nullable=False, index=True)
    file_name: Mapped[str] = mapped_column(String(512), nullable=False)
    total_size: Mapped[int] = mapped_column(BigInteger, nullable=False)
    chunk_size: Mapped[int] = mapped_column(Integer, nullable=False)
    uploaded_chunks: Mapped[str] = mapped_column(
        Text, nullable=False, default="[]"
    )
    status: Mapped[str] = mapped_column(
        String(16), nullable=False, default="uploading", index=True
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime, nullable=False, default=utc_now_naive
    )


class AdminJob(Base):
    """Durable progress for long-running scan and migration operations."""

    __tablename__ = "admin_jobs"
    __table_args__ = (
        CheckConstraint(
            "job_type IN ('scan_legacy', 'migrate_to_disk')",
            name="ck_admin_jobs_job_type",
        ),
        CheckConstraint(
            (
                "status IN ('queued', 'running', 'completed', "
                "'completed_with_errors', 'failed', 'cancelled')"
            ),
            name="ck_admin_jobs_status",
        ),
        Index("ix_admin_jobs_created_at", "created_at"),
    )

    job_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    job_type: Mapped[str] = mapped_column(String(32), nullable=False)
    status: Mapped[str] = mapped_column(
        String(32), nullable=False, default="queued", index=True
    )
    total_items: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    processed_items: Mapped[int] = mapped_column(
        Integer, nullable=False, default=0
    )
    succeeded_items: Mapped[int] = mapped_column(
        Integer, nullable=False, default=0
    )
    failed_items: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    current_path: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    error_message: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    result_json: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime, nullable=False, default=utc_now_naive
    )
    started_at: Mapped[Optional[datetime]] = mapped_column(
        DateTime, nullable=True
    )
    finished_at: Mapped[Optional[datetime]] = mapped_column(
        DateTime, nullable=True
    )


class ArchiveRule(Base):
    __tablename__ = "archive_rules"
    __table_args__ = (
        UniqueConstraint(
            "user_id", "folder_name", name="uq_archive_user_folder"
        ),
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    user_id: Mapped[int] = mapped_column(
        Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    folder_name: Mapped[str] = mapped_column(
        String(255), nullable=False, index=True
    )
    start_date: Mapped[date] = mapped_column(Date, nullable=False, index=True)
    end_date: Mapped[date] = mapped_column(Date, nullable=False, index=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime, nullable=False, default=utc_now_naive
    )


class User(Base):
    __tablename__ = "users"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    username: Mapped[str] = mapped_column(
        String(64), nullable=False, unique=True, index=True
    )
    display_name: Mapped[str] = mapped_column(String(128), nullable=False)
    password_hash: Mapped[str] = mapped_column(Text, nullable=False)
    is_admin: Mapped[bool] = mapped_column(Boolean, nullable=False, default=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime, nullable=False, default=utc_now_naive
    )

