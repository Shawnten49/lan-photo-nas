from __future__ import annotations

from .admin_service import AdminJobService
from .archive_service import ArchiveService
from .disk_manager import DiskManager
from .media_processor import MediaProcessor
from .upload_service import UploadCoordinator


disk_manager = DiskManager()
media_processor = MediaProcessor()
upload_coordinator = UploadCoordinator(processor=media_processor)
admin_job_service = AdminJobService(
    processor=media_processor,
    disk_manager=disk_manager,
)
archive_service = ArchiveService()

