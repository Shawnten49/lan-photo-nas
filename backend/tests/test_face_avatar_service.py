from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from backend.face_avatar_service import FaceAvatarService
from backend.models import MediaFace, MediaItem, StorageDisk


class FaceAvatarServiceTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temporary = tempfile.TemporaryDirectory()
        self.root = Path(self.temporary.name)
        self.pictures = self.root / "pictures"
        self.thumbnails = self.root / "thumbnails"
        self.avatars = self.root / "face_avatars"
        for directory in (self.pictures, self.thumbnails, self.avatars):
            directory.mkdir(parents=True, exist_ok=True)

    def tearDown(self) -> None:
        self.temporary.cleanup()

    def _image(self, path: Path, size: tuple[int, int]) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        image = Image.new("RGB", size, "#dde4d8")
        draw = ImageDraw.Draw(image)
        draw.ellipse(
            (
                size[0] * 0.3,
                size[1] * 0.2,
                size[0] * 0.7,
                size[1] * 0.75,
            ),
            fill="#b97f66",
        )
        image.save(path, "JPEG", quality=92)

    def _media(
        self,
        *,
        storage_type: str = "mac_local",
        relative_path: str = "user/202612/image.jpg",
        thumb_path: str = "user/2026/" + "a" * 64 + ".webp",
    ) -> MediaItem:
        return MediaItem(
            id=10,
            user_id=7,
            file_hash="a" * 64,
            file_name="image.jpg",
            media_type="image",
            taken_at=None,
            width=1000,
            height=800,
            duration=0,
            storage_type=storage_type,
            disk_uuid=None,
            relative_path=relative_path,
            folder_name="202612",
            thumb_path=thumb_path,
            file_size=1000,
            created_at=None,
        )

    @staticmethod
    def _face(face_id: int = 21) -> MediaFace:
        return MediaFace(
            id=face_id,
            media_id=10,
            cluster_id=None,
            bbox_x1=0.08,
            bbox_y1=0.12,
            bbox_x2=0.38,
            bbox_y2=0.51,
            det_score=0.95,
            embedding=np.zeros(512, dtype=np.float32).tobytes(),
            created_at=None,
        )

    def test_uses_original_as_hd_avatar_and_clamps_to_image(self) -> None:
        original = self.pictures / "user/202612/image.jpg"
        self._image(original, (1000, 800))
        media = self._media()
        face = self._face()
        service = FaceAvatarService(
            pictures_dir=self.pictures,
            thumbnails_dir=self.thumbnails,
            avatars_dir=self.avatars,
        )

        result = service.generate_for_face(media, face, None)

        self.assertTrue(result.is_hd)
        self.assertEqual(result.relative_path, "7/21.jpg")
        avatar_path = self.avatars / result.relative_path
        self.assertTrue(avatar_path.is_file())
        with Image.open(avatar_path) as avatar:
            self.assertEqual(avatar.size, (256, 256))
            self.assertEqual(avatar.format, "JPEG")

    def test_offline_external_disk_falls_back_to_thumbnail(self) -> None:
        thumb = self.thumbnails / self._media().thumb_path
        self._image(thumb, (600, 600))
        media = self._media(
            storage_type="external_disk",
            relative_path="user/202612/image.jpg",
        )
        media.disk_uuid = "00000000-0000-0000-0000-000000000001"
        disk = StorageDisk(
            disk_uuid=media.disk_uuid,
            disk_name="离线盘",
            mount_path=None,
            is_online=False,
            last_seen_at=None,
        )
        service = FaceAvatarService(
            pictures_dir=self.pictures,
            thumbnails_dir=self.thumbnails,
            avatars_dir=self.avatars,
        )

        result = service.generate_for_face(media, self._face(22), disk)

        self.assertFalse(result.is_hd)
        self.assertEqual(result.source_path, thumb.resolve())
        self.assertTrue((self.avatars / result.relative_path).is_file())

    def test_online_external_disk_uses_original(self) -> None:
        mount = self.root / "Volumes" / "PHOTO_DISK"
        original = mount / "user/202612/image.jpg"
        self._image(original, (1200, 900))
        media = self._media(
            storage_type="external_disk",
            relative_path="user/202612/image.jpg",
        )
        media.disk_uuid = "00000000-0000-0000-0000-000000000002"
        disk = StorageDisk(
            disk_uuid=media.disk_uuid,
            disk_name="照片盘",
            mount_path=str(mount),
            is_online=True,
            last_seen_at=None,
        )
        service = FaceAvatarService(
            pictures_dir=self.pictures,
            thumbnails_dir=self.thumbnails,
            avatars_dir=self.avatars,
        )

        result = service.generate_for_face(media, self._face(23), disk)

        self.assertTrue(result.is_hd)
        self.assertEqual(result.source_path, original.resolve())


if __name__ == "__main__":
    unittest.main()
