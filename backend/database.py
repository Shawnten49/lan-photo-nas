from __future__ import annotations

import asyncio
import logging
import os
import re
import shutil
from collections.abc import AsyncIterator
from typing import Any

from datetime import datetime
from pathlib import Path

from sqlalchemy import Connection, event
from sqlalchemy.ext.asyncio import (
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)
from sqlalchemy.orm import DeclarativeBase

from .config import DATABASE_PATH, THUMBNAILS_DIR, ensure_data_dirs


_SHA256_PATTERN = re.compile(r"^[a-fA-F0-9]{64}$")
logger = logging.getLogger(__name__)


class Base(DeclarativeBase):
    pass


ensure_data_dirs()

DATABASE_URL = f"sqlite+aiosqlite:///{DATABASE_PATH.as_posix()}"

engine = create_async_engine(
    DATABASE_URL,
    connect_args={
        "timeout": 30,
    },
    pool_pre_ping=True,
)


@event.listens_for(engine.sync_engine, "connect")
def _configure_sqlite(dbapi_connection: Any, _connection_record: Any) -> None:
    cursor = dbapi_connection.cursor()
    try:
        cursor.execute("PRAGMA journal_mode=WAL")
        cursor.execute("PRAGMA synchronous=NORMAL")
        cursor.execute("PRAGMA foreign_keys=ON")
        cursor.execute("PRAGMA busy_timeout=30000")
    finally:
        cursor.close()


AsyncSessionLocal = async_sessionmaker(
    bind=engine,
    class_=AsyncSession,
    expire_on_commit=False,
    autoflush=False,
)


async def get_session() -> AsyncIterator[AsyncSession]:
    async with AsyncSessionLocal() as session:
        yield session


async def init_db() -> None:
    # Importing registers every mapped table with Base.metadata.
    from . import models  # noqa: F401

    ensure_data_dirs()
    async with engine.begin() as connection:
        await connection.run_sync(Base.metadata.create_all)
        await connection.run_sync(_upgrade_existing_schema)
        await connection.run_sync(_upgrade_face_schema)
        await connection.run_sync(_upgrade_face_cluster_schema)
        await connection.run_sync(_upgrade_face_avatar_schema)
        await connection.run_sync(_upgrade_auth_schema)
        legacy_thumbnails = await connection.run_sync(
            _upgrade_thumbnail_paths
        )
    if legacy_thumbnails:
        await asyncio.to_thread(
            _remove_legacy_thumbnails,
            legacy_thumbnails,
        )


def _upgrade_existing_schema(connection: Connection) -> None:
    """Apply additive SQLite migrations that create_all cannot perform."""
    columns = {
        row[1]
        for row in connection.exec_driver_sql(
            "PRAGMA table_info(media_items)"
        ).fetchall()
    }
    if "folder_name" not in columns:
        connection.exec_driver_sql(
            "ALTER TABLE media_items ADD COLUMN folder_name TEXT"
        )
    connection.exec_driver_sql(
        "CREATE INDEX IF NOT EXISTS ix_media_items_folder_name "
        "ON media_items (folder_name)"
    )

    rows = connection.exec_driver_sql(
        "SELECT id, taken_at, relative_path, folder_name "
        "FROM media_items "
        "WHERE folder_name IS NULL OR folder_name = ''"
    ).fetchall()
    for media_id, taken_at, relative_path, _folder_name in rows:
        folder_name = _derive_folder_name(taken_at, relative_path)
        connection.exec_driver_sql(
            "UPDATE media_items SET folder_name = ? WHERE id = ?",
            (folder_name, media_id),
        )


def _derive_folder_name(taken_at: object, relative_path: str) -> str:
    path = Path(relative_path)
    parts = path.parts
    if len(parts) >= 2 and len(parts[0]) == 4 and parts[0].isdigit():
        second = parts[1]
        if len(second) == 7 and second[4] == "-" and second.replace("-", "").isdigit():
            return f"{parts[0]}{second[5:7]}"
    if parts and parts[0] not in {"_legacy", "."}:
        return parts[0]
    parsed: datetime | None
    if isinstance(taken_at, datetime):
        parsed = taken_at
    else:
        try:
            parsed = datetime.fromisoformat(str(taken_at))
        except ValueError:
            parsed = None
    return parsed.strftime("%Y%m") if parsed else "unknown"


def _upgrade_face_schema(connection: Connection) -> None:
    """Add face-recognition state to databases created before this feature."""
    columns = {
        row[1]
        for row in connection.exec_driver_sql(
            "PRAGMA table_info(media_items)"
        ).fetchall()
    }
    if "face_scanned" not in columns:
        connection.exec_driver_sql(
            "ALTER TABLE media_items "
            "ADD COLUMN face_scanned BOOLEAN NOT NULL DEFAULT 0"
        )
    connection.exec_driver_sql(
        "UPDATE media_items SET face_scanned = 0 "
        "WHERE face_scanned IS NULL"
    )
    connection.exec_driver_sql(
        "CREATE INDEX IF NOT EXISTS ix_media_items_face_scanned "
        "ON media_items (face_scanned)"
    )
    connection.exec_driver_sql(
        "CREATE INDEX IF NOT EXISTS ix_media_items_face_pending "
        "ON media_items (user_id, media_type, face_scanned, id)"
    )


def _upgrade_face_cluster_schema(connection: Connection) -> None:
    """Add persistent management state for manually ignored faces."""
    columns = {
        row[1]
        for row in connection.exec_driver_sql(
            "PRAGMA table_info(media_faces)"
        ).fetchall()
    }
    if "is_ignored" not in columns:
        connection.exec_driver_sql(
            "ALTER TABLE media_faces "
            "ADD COLUMN is_ignored BOOLEAN NOT NULL DEFAULT 0"
        )
    connection.exec_driver_sql(
        "UPDATE media_faces SET is_ignored = 0 "
        "WHERE is_ignored IS NULL"
    )
    connection.exec_driver_sql(
        "CREATE INDEX IF NOT EXISTS ix_media_faces_unassigned "
        "ON media_faces (cluster_id, is_ignored, media_id)"
    )


def _upgrade_face_avatar_schema(connection: Connection) -> None:
    """Add cache metadata for pre-cropped square face avatars."""
    columns = {
        row[1]
        for row in connection.exec_driver_sql(
            "PRAGMA table_info(media_faces)"
        ).fetchall()
    }
    if "avatar_path" not in columns:
        connection.exec_driver_sql(
            "ALTER TABLE media_faces ADD COLUMN avatar_path TEXT"
        )
    if "is_hd_avatar" not in columns:
        connection.exec_driver_sql(
            "ALTER TABLE media_faces "
            "ADD COLUMN is_hd_avatar BOOLEAN NOT NULL DEFAULT 0"
        )
    connection.exec_driver_sql(
        "UPDATE media_faces SET is_hd_avatar = 0 "
        "WHERE is_hd_avatar IS NULL"
    )
    connection.exec_driver_sql(
        "CREATE INDEX IF NOT EXISTS ix_media_faces_hd_avatar "
        "ON media_faces (is_hd_avatar, id)"
    )


def _upgrade_auth_schema(connection: Connection) -> None:
    """Rebuild legacy tables so user-scoped uniqueness replaces global keys."""
    from .password_utils import hash_password

    user_rows = connection.exec_driver_sql("SELECT id FROM users LIMIT 1").fetchall()
    if not user_rows:
        connection.exec_driver_sql(
            "INSERT INTO users "
            "(username, display_name, password_hash, is_admin, created_at) "
            "VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)",
            ("default", "admin", hash_password("1234"), 1),
        )
    connection.exec_driver_sql(
        "UPDATE users SET display_name = 'admin' "
        "WHERE username = 'default' "
        "AND display_name IN ('默认成员', 'Default Member')"
    )
    default_user_id = int(
        connection.exec_driver_sql("SELECT id FROM users ORDER BY id LIMIT 1")
        .scalar_one()
    )

    for table_name in ("media_items", "upload_tasks", "archive_rules"):
        table_info = connection.exec_driver_sql(
            f'PRAGMA table_info("{table_name}")'
        ).fetchall()
        columns = {row[1]: row for row in table_info}
        has_user_id = "user_id" in columns
        user_id_nullable = bool(
            has_user_id and columns["user_id"][3] == 0
        )
        null_owners = (
            connection.exec_driver_sql(
                f'SELECT 1 FROM "{table_name}" WHERE user_id IS NULL LIMIT 1'
            ).fetchone()
            if has_user_id
            else None
        )
        legacy_unique = _has_global_unique_index(
            connection,
            table_name,
            "file_hash" if table_name == "media_items" else "folder_name",
        )
        if has_user_id and not user_id_nullable and not null_owners and (
            not legacy_unique or table_name == "upload_tasks"
        ):
            connection.exec_driver_sql(
                f'UPDATE "{table_name}" SET "user_id" = ? '
                'WHERE "user_id" IS NULL',
                (default_user_id,),
            )
            continue

        backup_name = f"_{table_name}_auth_migration"
        connection.exec_driver_sql(f'DROP TABLE IF EXISTS "{backup_name}"')
        connection.exec_driver_sql(
            f'CREATE TABLE "{backup_name}" AS SELECT * FROM "{table_name}"'
        )
        connection.exec_driver_sql(f'DROP TABLE "{table_name}"')

        table = Base.metadata.tables[table_name]
        table.create(bind=connection)
        copy_columns = [
            column.name
            for column in table.columns
            if column.name != "user_id" and column.name in columns
        ]
        quoted_columns = ", ".join(f'"{name}"' for name in copy_columns)
        select_values = ", ".join(f'"{name}"' for name in copy_columns)
        connection.exec_driver_sql(
            f'INSERT INTO "{table_name}" ({quoted_columns}, "user_id") '
            f'SELECT {select_values}, ? FROM "{backup_name}"',
            (default_user_id,),
        )
        connection.exec_driver_sql(f'DROP TABLE "{backup_name}"')

    connection.exec_driver_sql(
        "CREATE UNIQUE INDEX IF NOT EXISTS uq_media_user_hash "
        "ON media_items (user_id, file_hash)"
    )
    connection.exec_driver_sql(
        "CREATE UNIQUE INDEX IF NOT EXISTS uq_archive_user_folder "
        "ON archive_rules (user_id, folder_name)"
    )


def _has_global_unique_index(
    connection: Connection,
    table_name: str,
    column_name: str,
) -> bool:
    """Return whether a legacy single-column UNIQUE constraint still exists."""
    indexes = connection.exec_driver_sql(
        f'PRAGMA index_list("{table_name}")'
    ).fetchall()
    for index in indexes:
        if not int(index[2]):
            continue
        index_columns = [
            row[2]
            for row in connection.exec_driver_sql(
                f'PRAGMA index_info("{index[1]}")'
            ).fetchall()
        ]
        if index_columns == [column_name]:
            return True
    return False


def _upgrade_thumbnail_paths(connection: Connection) -> list[Path]:
    """Link legacy thumbnails into member directories and update metadata."""
    rows = connection.exec_driver_sql(
        "SELECT media_items.id, media_items.file_hash, "
        "media_items.thumb_path, media_items.taken_at, users.username "
        "FROM media_items JOIN users ON users.id = media_items.user_id"
    ).fetchall()
    legacy_sources: set[Path] = set()
    root = THUMBNAILS_DIR.absolute()
    user_roots = {
        root / str(username)
        for _media_id, _file_hash, _stored_path, _taken_at, username in rows
        if _valid_username(str(username))
    }
    for media_id, file_hash, stored_path, taken_at, username in rows:
        normalized_hash = str(file_hash).lower()
        if (
            not _SHA256_PATTERN.fullmatch(normalized_hash)
            or not _valid_username(str(username))
        ):
            continue

        year = _taken_at_year(taken_at)
        if year is None:
            continue
        relative = Path(
            str(username),
            year,
            f"{normalized_hash}.webp",
        )
        target = _safe_thumbnail_path(root, relative)
        if target is None:
            continue

        source = _safe_thumbnail_path(root, str(stored_path or ""))
        try:
            target.parent.mkdir(parents=True, exist_ok=True)
            if not target.is_file() and source is not None and source.is_file():
                _link_or_copy_thumbnail(source, target)
        except OSError as exc:
            logger.warning(
                "Cannot migrate thumbnail for media %s to %s: %s",
                media_id,
                target,
                exc,
            )
            continue

        if not target.is_file() and not (
            source is not None and source.is_file()
        ):
            continue

        canonical = relative.as_posix()
        if stored_path != canonical:
            connection.exec_driver_sql(
                "UPDATE media_items SET thumb_path = ? WHERE id = ?",
                (canonical, media_id),
            )
        if (
            source is not None
            and source.is_file()
            and source != target
            and (
                _is_relative_to(source, root / str(username))
                or not any(
                    _is_relative_to(source, user_root)
                    for user_root in user_roots
                )
            )
        ):
            legacy_sources.add(source)
    return sorted(legacy_sources)


def _link_or_copy_thumbnail(source: Path, target: Path) -> None:
    try:
        os.link(source, target)
    except OSError:
        shutil.copy2(source, target)


def _remove_legacy_thumbnails(paths: list[Path]) -> None:
    """Remove only pre-canonical thumbnails after the DB commit succeeds."""
    for path in paths:
        try:
            path.unlink(missing_ok=True)
        except OSError:
            # A stale duplicate is safer than risking a current-user thumbnail.
            pass


def _valid_username(username: str) -> bool:
    return (
        bool(username)
        and Path(username).name == username
        and username not in {".", ".."}
        and "\x00" not in username
    )


def _taken_at_year(value: object) -> str | None:
    if isinstance(value, datetime):
        return f"{value:%Y}"
    text = str(value or "").strip()
    if len(text) >= 4 and text[:4].isdigit():
        year = int(text[:4])
        if 1900 <= year <= 2100:
            return text[:4]
    return None


def _safe_thumbnail_path(root: Path, relative_path: str) -> Path | None:
    if not relative_path:
        return None
    relative = Path(relative_path)
    if relative.is_absolute() or ".." in relative.parts:
        return None
    candidate = Path(os.path.normpath(root / relative))
    try:
        candidate.relative_to(root)
    except ValueError:
        return None
    return candidate


def _is_relative_to(path: Path, root: Path) -> bool:
    try:
        path.relative_to(root)
        return True
    except ValueError:
        return False


async def close_db() -> None:
    await engine.dispose()

