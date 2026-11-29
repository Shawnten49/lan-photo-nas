package com.lanphotonas.app.ui

import com.lanphotonas.app.data.LocalMediaEntity
import com.lanphotonas.app.data.BACKUP_BACKED_UP
import com.lanphotonas.app.network.MediaItemDto
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

enum class UnifiedMediaState {
    LOCAL_ONLY,
    BACKED_UP_MAC,
    ARCHIVED_DISK_ONLINE,
    ARCHIVED_DISK_OFFLINE,
}

data class UnifiedMedia(
    val key: String,
    val fileHash: String,
    val fileName: String,
    val mediaType: String,
    val takenAtMillis: Long,
    val fileSize: Long,
    val folderName: String?,
    val state: UnifiedMediaState,
    val localUri: String?,
    val thumbnailUrl: String?,
    val rawUrl: String?,
    val remote: MediaItemDto?,
    val diskName: String?,
    val isAvailable: Boolean,
)

data class MediaDateGroup(
    val date: LocalDate,
    val items: List<UnifiedMedia>,
)

fun mergeTimeline(
    localMedia: List<LocalMediaEntity>,
    remoteMedia: List<MediaItemDto>,
    baseUrl: String,
): List<UnifiedMedia> {
    val remoteByHash = remoteMedia.associateBy { it.fileHash.lowercase() }
    val localByHash = localMedia
        .mapNotNull { media -> media.fileHash?.lowercase()?.let { it to media } }
        .toMap()
    val merged = LinkedHashMap<String, UnifiedMedia>()

    remoteMedia.forEach { remote ->
        val hash = remote.fileHash.lowercase()
        val local = localByHash[hash]
        merged[hash] = UnifiedMedia(
            key = "remote-${remote.id}-$hash",
            fileHash = hash,
            fileName = remote.fileName,
            mediaType = remote.mediaType,
            takenAtMillis = parseBackendDateMillis(remote.takenAt),
            fileSize = remote.fileSize,
            folderName = remote.folderName,
            state = when {
                remote.storageType == "external_disk" && !remote.isOnline ->
                    UnifiedMediaState.ARCHIVED_DISK_OFFLINE
                remote.storageType == "external_disk" ->
                    UnifiedMediaState.ARCHIVED_DISK_ONLINE
                else -> UnifiedMediaState.BACKED_UP_MAC
            },
            localUri = local?.uri,
            thumbnailUrl = absoluteUrl(baseUrl, remote.thumbUrl),
            rawUrl = absoluteUrl(baseUrl, remote.rawUrl),
            remote = remote,
            diskName = remote.diskName,
            isAvailable = remote.isAvailable && remote.isOnline,
        )
    }

    localMedia.asSequence()
        .filter { it.backupState != BACKUP_BACKED_UP }
        .filter { !it.fileHash.isNullOrBlank() }
        .forEach { local ->
            val hash = local.fileHash!!.lowercase()
            if (remoteByHash.containsKey(hash)) return@forEach
            merged.putIfAbsent(
                hash,
                UnifiedMedia(
                    key = "local-${local.uri}-$hash",
                    fileHash = hash,
                    fileName = local.fileName,
                    mediaType = local.mediaType,
                    takenAtMillis = local.dateTakenMillis
                        ?: local.dateModifiedMillis
                        ?: local.lastSeenAtMillis,
                    fileSize = local.fileSize,
                    folderName = Instant.ofEpochMilli(
                        local.dateTakenMillis
                            ?: local.dateModifiedMillis
                            ?: local.lastSeenAtMillis,
                    ).atZone(ZoneId.systemDefault()).format(
                        java.time.format.DateTimeFormatter.ofPattern("yyyyMM"),
                    ),
                    state = UnifiedMediaState.LOCAL_ONLY,
                    localUri = local.uri,
                    thumbnailUrl = local.uri,
                    rawUrl = local.uri,
                    remote = null,
                    diskName = null,
                    isAvailable = true,
                ),
            )
        }

    return merged.values.sortedByDescending { it.takenAtMillis }
}

/**
 * Folder details are server-scoped. Phone-only media has no reliable mapping to
 * a custom event folder, so it must not be appended to every folder view.
 */
fun mergeFolderTimeline(
    localMedia: List<LocalMediaEntity>,
    remoteMedia: List<MediaItemDto>,
    baseUrl: String,
): List<UnifiedMedia> {
    val remoteHashes = remoteMedia.mapTo(hashSetOf()) {
        it.fileHash.lowercase()
    }
    val matchingLocalMedia = localMedia.filter { local ->
        local.fileHash?.lowercase() in remoteHashes
    }
    return mergeTimeline(
        localMedia = matchingLocalMedia,
        remoteMedia = remoteMedia,
        baseUrl = baseUrl,
    )
}

fun groupByLocalDate(items: List<UnifiedMedia>): List<MediaDateGroup> {
    val zone = ZoneId.systemDefault()
    return items
        .groupBy {
            Instant.ofEpochMilli(it.takenAtMillis).atZone(zone).toLocalDate()
        }
        .toSortedMap(compareByDescending { it })
        .map { (date, media) -> MediaDateGroup(date, media) }
}

fun parseBackendDateMillis(value: String): Long = runCatching {
    val normalized = value.replace("Z", "")
    if (normalized.contains("T")) {
        LocalDateTime.parse(normalized).atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    } else {
        Instant.parse(value).toEpochMilli()
    }
}.getOrElse {
    runCatching { Instant.parse(value).toEpochMilli() }.getOrDefault(0L)
}

private fun absoluteUrl(baseUrl: String, path: String): String {
    if (path.startsWith("http://") || path.startsWith("https://")) return path
    return "${baseUrl.trimEnd('/')}/${path.trimStart('/')}"
}

