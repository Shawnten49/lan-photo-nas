from __future__ import annotations

import tempfile
import unittest
import uuid
from datetime import datetime
from pathlib import Path
from unittest.mock import AsyncMock, patch

from fastapi.responses import JSONResponse
from sqlalchemy import event
from sqlalchemy.ext.asyncio import (
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)

from backend.database import Base
from backend.models import MediaItem, UploadTask, User
from backend.routers.upload import complete_upload
from backend.upload_service import (
    TrialLimitReachedError,
    UploadCoordinator,
)


class UploadTrialLimitTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self) -> None:
        self.temporary = tempfile.TemporaryDirectory()
        root = Path(self.temporary.name)
        self.engine = create_async_engine("sqlite+aiosqlite:///:memory:")

        @event.listens_for(self.engine.sync_engine, "connect")
        def _foreign_keys(connection, _record) -> None:
            cursor = connection.cursor()
            cursor.execute("PRAGMA foreign_keys=ON")
            cursor.close()

        async with self.engine.begin() as connection:
            await connection.run_sync(Base.metadata.create_all)
        self.session_factory = async_sessionmaker(
            self.engine,
            class_=AsyncSession,
            expire_on_commit=False,
            autoflush=False,
        )
        self.session = self.session_factory()
        self.user = User(
            username="trial-user",
            display_name="Trial User",
            password_hash="hash",
            is_admin=False,
        )
        self.session.add(self.user)
        await self.session.commit()
        self.coordinator = UploadCoordinator(
            temp_dir=root / "temp",
            pictures_dir=root / "pictures",
            thumbnails_dir=root / "thumbnails",
        )

    async def asyncTearDown(self) -> None:
        await self.session.close()
        await self.engine.dispose()
        self.temporary.cleanup()

    async def _fill_trial_limit(self) -> None:
        for index in range(100):
            file_hash = f"{index:064x}"
            self.session.add(
                MediaItem(
                    user_id=self.user.id,
                    file_hash=file_hash,
                    file_name=f"image-{index}.jpg",
                    media_type="image",
                    taken_at=datetime(2026, 12, 2),
                    width=100,
                    height=100,
                    duration=0,
                    storage_type="mac_local",
                    disk_uuid=None,
                    relative_path=f"trial-user/202612/{file_hash}.jpg",
                    folder_name="202612",
                    thumb_path=f"trial-user/2026/{file_hash}.webp",
                    file_size=100,
                )
            )
        await self.session.commit()

    async def test_complete_rejects_upload_when_trial_is_full(self) -> None:
        await self._fill_trial_limit()
        task = UploadTask(
            task_id=str(uuid.uuid4()),
            user_id=self.user.id,
            file_hash="f" * 64,
            file_name="overflow.jpg",
            total_size=100,
            chunk_size=100,
            uploaded_chunks="[0]",
            status="uploading",
        )
        self.session.add(task)
        await self.session.commit()

        with patch(
            "backend.upload_service.get_license_status",
            new=AsyncMock(
                return_value={
                    "is_pro": False,
                    "current_count": 100,
                }
            ),
        ):
            with self.assertRaises(TrialLimitReachedError) as raised:
                await self.coordinator.complete(
                    self.session,
                    user_id=self.user.id,
                    task_id=task.task_id,
                )

        self.assertEqual(raised.exception.status_code, 402)

    async def test_existing_media_still_returns_instant_completion_at_limit(
        self,
    ) -> None:
        await self._fill_trial_limit()
        existing_hash = f"{0:064x}"
        task = UploadTask(
            task_id=str(uuid.uuid4()),
            user_id=self.user.id,
            file_hash=existing_hash,
            file_name="image-0.jpg",
            total_size=100,
            chunk_size=100,
            uploaded_chunks="[]",
            status="uploading",
        )
        self.session.add(task)
        await self.session.commit()

        with patch(
            "backend.upload_service.get_license_status",
            new=AsyncMock(
                return_value={
                    "is_pro": False,
                    "current_count": 100,
                }
            ),
        ):
            media = await self.coordinator.complete(
                self.session,
                user_id=self.user.id,
                task_id=task.task_id,
            )

        await self.session.refresh(task)
        self.assertEqual(media.file_hash, existing_hash)
        self.assertEqual(task.status, "completed")

    async def test_complete_route_returns_standard_trial_limit_json(self) -> None:
        with patch(
            "backend.routers.upload.upload_coordinator.complete",
            new=AsyncMock(side_effect=TrialLimitReachedError()),
        ):
            response = await complete_upload(
                task_id="task-id",
                session=self.session,
                current_user=self.user,
            )

        self.assertIsInstance(response, JSONResponse)
        self.assertEqual(response.status_code, 402)
        self.assertIn(b'"error":"trial_limit_reached"', response.body)


if __name__ == "__main__":
    unittest.main()
