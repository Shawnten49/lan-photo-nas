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

