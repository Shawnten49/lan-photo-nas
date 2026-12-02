package com.lanphotonas.app.network

data class UploadInitRequest(
    val fileHash: String,
    val fileName: String,
    val totalSize: Long,
    val chunkSize: Int,
    val takenAtMillis: Long?,
)

data class UploadInitResponse(
    val status: String,
    val mediaId: Long?,
    val taskId: String?,
    val uploadedChunks: Set<Int>,
)

data class UploadCompleteResponse(
    val mediaId: Long,
    val fileHash: String,
)

data class HashCheckResponse(
    val completedHashes: Set<String>,
)

data class MediaItemDto(
    val id: Long,
    val fileHash: String,
    val fileName: String,
    val mediaType: String,
    val takenAt: String,
    val width: Int,
    val height: Int,
    val duration: Double,
    val storageType: String,
    val diskUuid: String?,
    val relativePath: String,
    val folderName: String,
    val thumbPath: String,
    val fileSize: Long,
    val createdAt: String,
    val thumbUrl: String,
    val rawUrl: String,
    val diskName: String?,
    val isOnline: Boolean,
    val isAvailable: Boolean,
)

data class MediaFolderDto(
    val folderName: String,
    val coverMediaId: Long,
    val coverThumbUrl: String,
    val coverMediaType: String,
    val mediaCount: Int,
    val totalSize: Long,
    val storageLocation: String,
    val macLocalCount: Int,
    val externalDiskCount: Int,
)

data class ArchiveRuleDto(
    val id: Long,
    val folderName: String,
    val startDate: String,
    val endDate: String,
    val createdAt: String,
)

data class ArchiveRuleCreate(
    val folderName: String,
    val startDate: String,
    val endDate: String,
    val applyImmediately: Boolean,
)

data class TimelinePageDto(
    val items: List<MediaItemDto>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
    val totalPages: Int,
)

data class LoginResponseDto(
    val accessToken: String,
    val user: AuthUser,
)

data class ServerLicenseStatus(
    val isPro: Boolean = false,
    val licenseId: String? = null,
    val tier: String = "FREE",
    val trialLimit: Int = 100,
    val currentCount: Int = 0,
) {
    val remainingTrialSlots: Int
        get() = if (isPro) {
            Int.MAX_VALUE
        } else {
            (trialLimit - currentCount).coerceAtLeast(0)
        }
}

class LanPhotoApiException(
    val statusCode: Int,
    val responseBody: String,
    message: String,
    val errorCode: String? = null,
) : Exception(message)

