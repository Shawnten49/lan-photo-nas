from __future__ import annotations

import re
from datetime import date, datetime
from pathlib import Path
from typing import Literal, Optional

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator


SHA256_PATTERN = re.compile(r"^[a-fA-F0-9]{64}$")


class UploadInitRequest(BaseModel):
    file_hash: str = Field(pattern=r"^[a-fA-F0-9]{64}$")
    file_name: str = Field(min_length=1, max_length=512)
    total_size: int = Field(gt=0)
    chunk_size: int = Field(default=4 * 1024 * 1024, gt=0, le=64 * 1024 * 1024)
    taken_at: Optional[datetime] = None

    @field_validator("file_name")
    @classmethod
    def validate_file_name(cls, value: str) -> str:
        if value in {".", ".."} or Path(value).name != value:
            raise ValueError("file_name must not contain path components")
        if "\x00" in value:
            raise ValueError("file_name must not contain NUL characters")
        return value


class UploadChunkResponse(BaseModel):
    task_id: str
    chunk_index: int
    uploaded_chunks: list[int]


class UploadCompleteResponse(BaseModel):
    status: Literal["completed"]
    media_id: int
    file_hash: str
    taken_at: datetime


class CheckHashesRequest(BaseModel):
    hashes: list[str] = Field(min_length=1, max_length=10000)

    @field_validator("hashes")
    @classmethod
    def validate_hashes(cls, values: list[str]) -> list[str]:
        normalized: list[str] = []
        for value in values:
            lowered = value.lower()
            if not SHA256_PATTERN.fullmatch(lowered):
                raise ValueError("every hash must be a 64-character SHA256 value")
            normalized.append(lowered)
        return list(dict.fromkeys(normalized))


class CheckHashesResponse(BaseModel):
    completed_hashes: list[str]


class UserResponse(BaseModel):
    id: int
    username: str
    display_name: str
    is_admin: bool = False


class PublicUserResponse(BaseModel):
    id: int
    username: str
    display_name: str


class LoginRequest(BaseModel):
    username: str = Field(min_length=1, max_length=64)
    password: str = Field(min_length=4, max_length=64)


class LoginResponse(BaseModel):
    access_token: str
    token_type: Literal["bearer"] = "bearer"
    user: UserResponse


class LicenseStatusResponse(BaseModel):
    is_pro: bool
    license_id: Optional[str]
    tier: Literal["FREE", "PRO"]
    trial_limit: int
    current_count: int


class LicenseActivateRequest(BaseModel):
    license_key: str = Field(min_length=1, max_length=16384)

    @field_validator("license_key")
    @classmethod
    def normalize_license_key(cls, value: str) -> str:
        normalized = value.strip()
        if not normalized:
            raise ValueError("license_key must not be blank")
        return normalized


class UserCreateRequest(BaseModel):
    username: str = Field(
        min_length=2,
        max_length=32,
        pattern=r"^[A-Za-z0-9_-]+$",
    )
    display_name: str = Field(min_length=1, max_length=128)
    password: str = Field(min_length=4, max_length=64)


class PasswordResetRequest(BaseModel):
    password: str = Field(min_length=4, max_length=64)


class DiskRegisterRequest(BaseModel):
    mount_path: str = Field(min_length=1)
    disk_name: str = Field(min_length=1, max_length=255)

    @field_validator("disk_name")
    @classmethod
    def normalize_disk_name(cls, value: str) -> str:
        normalized = value.strip()
        if not normalized:
            raise ValueError("disk_name must not be blank")
        return normalized


class DiskMetadata(BaseModel):
    model_config = ConfigDict(extra="ignore")

    disk_uuid: str
    disk_name: str
    format_version: int = 1


class DiskResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    disk_uuid: str
    disk_name: str
    mount_path: Optional[str]
    is_online: bool
    last_seen_at: Optional[datetime]


class NetworkInfoResponse(BaseModel):
    ips: list[str]
    port: int
    device_name: str
    os_type: Literal["windows", "macos", "linux", "other"]
    default_storage_path: str


class CapabilitiesResponse(BaseModel):
    face_recognition: bool


class DiskCandidateResponse(BaseModel):
    volume_name: str
    mount_path: str
    metadata: Optional[DiskMetadata]


class MediaItemResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: int
    user_id: int
    username: str
    display_name: str
    file_hash: str
    file_name: str
    media_type: Literal["image", "video"]
    taken_at: datetime
    width: int
    height: int
    duration: float
    storage_type: Literal["mac_local", "external_disk"]
    disk_uuid: Optional[str]
    relative_path: str
    folder_name: str
    thumb_path: str
    file_size: int
    created_at: datetime
    thumb_url: str
    raw_url: str
    disk_name: Optional[str]
    is_online: bool
    is_available: bool


class MediaListResponse(BaseModel):
    items: list[MediaItemResponse]
    total: int
    limit: int
    offset: int


class TimelineResponse(BaseModel):
    items: list[MediaItemResponse]
    total: int
    page: int
    page_size: int
    total_pages: int
    year: Optional[int]
    month: Optional[int]
    day: Optional[int]
    storage_type: Literal["all", "mac_local", "external_disk"]
    folder_name: Optional[str]


class MediaStatsResponse(BaseModel):
    total_items: int
    total_images: int
    total_videos: int
    mac_local_count: int
    external_disk_count: int
    mac_local_bytes: int
    external_disk_bytes: int


class MediaFolderResponse(BaseModel):
    user_id: int
    username: str
    display_name: str
    folder_name: str
    cover_media_id: int
    cover_thumb_url: str
    cover_media_type: Literal["image", "video"]
    media_count: int
    total_size: int
    storage_location: Literal["mac_local", "external_disk", "mixed"]
    mac_local_count: int
    external_disk_count: int


class FaceScanRequest(BaseModel):
    user_id: Optional[int] = Field(default=None, gt=0)


class FaceScanStatusResponse(BaseModel):
    job_id: Optional[str]
    user_id: int
    status: Literal[
        "idle",
        "queued",
        "running",
        "completed",
        "completed_with_errors",
        "failed",
        "cancelled",
    ]
    total_items: int
    processed_items: int
    succeeded_items: int
    no_face_items: int
    faces_detected: int
    failed_items: int
    pending_items: int
    progress_percent: float
    current_media_id: Optional[int]
    current_file_name: Optional[str]
    error_message: Optional[str]
    errors: list[str]
    providers: list[str]
    started_at: Optional[datetime]
    finished_at: Optional[datetime]


class FaceClusterRunRequest(BaseModel):
    user_id: Optional[int] = Field(default=None, gt=0)


class FaceClusterRunResponse(BaseModel):
    user_id: int
    incremental_matches: int
    clusters_created: int
    dbscan_faces: int
    remaining_unclustered: int
    duration_ms: float


class FaceClusterResponse(BaseModel):
    id: int
    user_id: int
    name: str
    cover_face_id: Optional[int]
    face_count: int
    is_hidden: bool
    created_at: datetime
    cover_thumb_path: Optional[str]
    cover_thumb_url: Optional[str]
    cover_width: Optional[int]
    cover_height: Optional[int]
    avatar_path: Optional[str]
    avatar_url: Optional[str]
    is_hd_avatar: bool
    bbox_x1: Optional[float]
    bbox_y1: Optional[float]
    bbox_x2: Optional[float]
    bbox_y2: Optional[float]


class FaceClusterUpdateRequest(BaseModel):
    name: Optional[str] = Field(default=None, min_length=1, max_length=128)
    cover_face_id: Optional[int] = Field(default=None, gt=0)
    is_hidden: Optional[bool] = None

    @field_validator("name")
    @classmethod
    def strip_name(cls, value: Optional[str]) -> Optional[str]:
        if value is None:
            return None
        normalized = value.strip()
        if not normalized:
            raise ValueError("name must not be blank")
        return normalized

    @model_validator(mode="after")
    def require_change(self) -> "FaceClusterUpdateRequest":
        if (
            self.name is None
            and self.cover_face_id is None
            and self.is_hidden is None
        ):
            raise ValueError("at least one cluster field must be provided")
        return self


class FaceClusterMergeRequest(BaseModel):
    source_cluster_ids: list[int] = Field(min_length=1, max_length=100)
    target_cluster_id: int = Field(gt=0)

    @field_validator("source_cluster_ids")
    @classmethod
    def normalize_source_ids(cls, values: list[int]) -> list[int]:
        normalized = [value for value in values if value > 0]
        if not normalized:
            raise ValueError("source_cluster_ids must contain positive IDs")
        return list(dict.fromkeys(normalized))


class FaceClusterDetachRequest(BaseModel):
    face_ids: list[int] = Field(min_length=1, max_length=10000)
    action: Literal["new_cluster", "ignore"]

    @field_validator("face_ids")
    @classmethod
    def normalize_face_ids(cls, values: list[int]) -> list[int]:
        normalized = [value for value in values if value > 0]
        if not normalized:
            raise ValueError("face_ids must contain positive IDs")
        return list(dict.fromkeys(normalized))


class FaceClusterMediaItemResponse(BaseModel):
    id: int
    user_id: int
    username: str
    display_name: str
    file_hash: str
    file_name: str
    media_type: Literal["image", "video"]
    storage_type: Literal["mac_local", "external_disk"]
    disk_uuid: Optional[str]
    relative_path: str
    folder_name: str
    thumb_path: str
    thumb_url: str
    raw_url: str
    taken_at: datetime
    width: int
    height: int
    duration: float
    file_size: int
    created_at: datetime
    disk_name: Optional[str]
    is_online: bool
    is_available: bool
    face_ids: list[int]
    faces: list["FaceInMediaResponse"]


class FaceInMediaResponse(BaseModel):
    id: int
    bbox_x1: float
    bbox_y1: float
    bbox_x2: float
    bbox_y2: float
    det_score: float


FaceClusterMediaItemResponse.model_rebuild()


class FaceClusterMediaPageResponse(BaseModel):
    cluster_id: int
    total: int
    page: int
    page_size: int
    total_pages: int
    items: list[FaceClusterMediaItemResponse]


class FaceClusterDetachResponse(BaseModel):
    action: Literal["new_cluster", "ignore"]
    affected_faces: int
    original_cluster: Optional[FaceClusterResponse]
    new_cluster: Optional[FaceClusterResponse]


class ArchiveRuleCreate(BaseModel):
    folder_name: str = Field(
        min_length=8,
        max_length=255,
        pattern=r"^\d{8}(?:[-_]?[\w\u4e00-\u9fff-]+)?$",
    )
    start_date: date
    end_date: Optional[date] = None
    apply_immediately: bool = False
    user_id: Optional[int] = Field(default=None, gt=0)

    @model_validator(mode="after")
    def validate_dates(self) -> "ArchiveRuleCreate":
        if self.end_date is None:
            self.end_date = self.start_date
        if self.end_date < self.start_date:
            raise ValueError("end_date cannot be earlier than start_date")
        if not self.folder_name.startswith(self.start_date.strftime("%Y%m%d")):
            raise ValueError(
                "folder_name must start with start_date formatted as YYYYMMDD"
            )
        return self


class ArchiveRuleResponse(BaseModel):
    id: int
    user_id: int
    folder_name: str
    start_date: date
    end_date: date
    created_at: datetime


class AdminScanRequest(BaseModel):
    path: str = Field(min_length=1)
    user_id: Optional[int] = Field(default=None, gt=0)

    @field_validator("path")
    @classmethod
    def absolute_path(cls, value: str) -> str:
        normalized = value.strip()
        if not Path(normalized).expanduser().is_absolute():
            raise ValueError("path must be absolute")
        return normalized


class AdminMigrateRequest(BaseModel):
    disk_uuid: str = Field(min_length=1, max_length=36)
    user_id: Optional[int] = Field(default=None, gt=0)
    media_ids: Optional[list[int]] = Field(default=None, max_length=10000)
    year: Optional[int] = Field(default=None, ge=1900, le=2100)
    month: Optional[int] = Field(default=None, ge=1, le=12)
    folder_name: Optional[str] = Field(
        default=None,
        min_length=6,
        max_length=255,
        pattern=r"^(?:\d{6}|\d{8}(?:[-_]?[\w\u4e00-\u9fff-]+)?)$",
    )

    @field_validator("media_ids")
    @classmethod
    def normalize_media_ids(
        cls, values: Optional[list[int]]
    ) -> Optional[list[int]]:
        if values is None:
            return None
        normalized = [value for value in values if value > 0]
        if not normalized:
            raise ValueError("media_ids must contain positive IDs")
        return list(dict.fromkeys(normalized))

    @model_validator(mode="after")
    def validate_selector(self) -> "AdminMigrateRequest":
        if self.month is not None and self.year is None:
            raise ValueError("month requires year")
        selector_count = sum(
            value is not None
            for value in (self.media_ids, self.year, self.folder_name)
        )
        if selector_count != 1:
            raise ValueError(
                "use exactly one of media_ids, year/month or folder_name"
            )
        return self


class AdminJobResponse(BaseModel):
    job_id: str
    job_type: Literal["scan_legacy", "migrate_to_disk"]
    status: Literal[
        "queued",
        "running",
        "completed",
        "completed_with_errors",
        "failed",
        "cancelled",
    ]
    total_items: int
    processed_items: int
    succeeded_items: int
    failed_items: int
    progress_percent: float
    current_path: Optional[str]
    error_message: Optional[str]
    result: Optional[dict]
    created_at: datetime
    started_at: Optional[datetime]
    finished_at: Optional[datetime]


