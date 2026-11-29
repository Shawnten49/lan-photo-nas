package com.lanphotonas.app.ui

import com.lanphotonas.app.data.BACKUP_BACKED_UP
import com.lanphotonas.app.data.BACKUP_NOT_BACKED_UP
import com.lanphotonas.app.data.LocalMediaEntity
import com.lanphotonas.app.network.MediaItemDto
import org.junit.Assert.assertEquals
import org.junit.Test

class UnifiedMediaTest {
    @Test
    fun remoteBackupWinsWhenLocalAndRemoteShareHash() {
        val hash = "a".repeat(64)
        val local = localMedia(hash, BACKUP_NOT_BACKED_UP)
        val remote = remoteMedia(hash, online = true)

        val merged = mergeTimeline(
            localMedia = listOf(local),
            remoteMedia = listOf(remote),
            baseUrl = "http://192.168.1.10:8000",
        )

        assertEquals(1, merged.size)
        assertEquals(UnifiedMediaState.ARCHIVED_DISK_ONLINE, merged.single().state)
        assertEquals(
            "http://192.168.1.10:8000/api/media/thumbnail/7",
            merged.single().thumbnailUrl,
        )
    }

    @Test
    fun offlineDiskStillMergesWithLocalPlaceholder() {
        val hash = "b".repeat(64)
        val merged = mergeTimeline(
            localMedia = listOf(localMedia(hash, BACKUP_BACKED_UP)),
            remoteMedia = listOf(remoteMedia(hash, online = false)),
            baseUrl = "http://192.168.1.10:8000",
        )

        assertEquals(UnifiedMediaState.ARCHIVED_DISK_OFFLINE, merged.single().state)
        assertEquals("冷备盘", merged.single().diskName)
    }

    @Test
    fun unbackedLocalMediaRemainsVisible() {
        val hash = "c".repeat(64)
        val merged = mergeTimeline(
            localMedia = listOf(localMedia(hash, BACKUP_NOT_BACKED_UP)),
            remoteMedia = emptyList(),
            baseUrl = "http://192.168.1.10:8000",
        )

        assertEquals(UnifiedMediaState.LOCAL_ONLY, merged.single().state)
        assertEquals("content://media/external/images/media/9", merged.single().rawUrl)
    }

    @Test
    fun folderTimelineDoesNotAppendUnrelatedPhoneOnlyMedia() {
        val remoteHash = "d".repeat(64)
        val folderItems = mergeFolderTimeline(
            localMedia = listOf(
                localMedia(remoteHash, BACKUP_BACKED_UP),
                localMedia("e".repeat(64), BACKUP_NOT_BACKED_UP),
            ),
            remoteMedia = listOf(remoteMedia(remoteHash, online = true)),
            baseUrl = "http://192.168.1.10:8000",
        )

        assertEquals(1, folderItems.size)
        assertEquals(remoteHash, folderItems.single().fileHash)
        assertEquals(
            "content://media/external/images/media/9",
            folderItems.single().localUri,
        )
        assertEquals(UnifiedMediaState.ARCHIVED_DISK_ONLINE, folderItems.single().state)
    }

    private fun localMedia(hash: String, backupState: String): LocalMediaEntity =
        LocalMediaEntity(
            uri = "content://media/external/images/media/9",
            mediaStoreId = 9,
            mediaType = "image",
            fileName = "IMG_20261129_100000.jpg",
            mimeType = "image/jpeg",
            fileSize = 1024,
            dateTakenMillis = 1_796_000_000_000,
            dateModifiedMillis = 1_796_000_000_000,
            bucketName = "Camera",
            durationMillis = null,
            fileHash = hash,
            backupState = backupState,
            lastSeenAtMillis = 1_796_000_000_000,
        )

    private fun remoteMedia(hash: String, online: Boolean): MediaItemDto =
        MediaItemDto(
            id = 7,
            fileHash = hash,
            fileName = "IMG_20261129_100000.jpg",
            mediaType = "image",
            takenAt = "2026-11-29T10:00:00",
            width = 1200,
            height = 800,
            duration = 0.0,
            storageType = "external_disk",
            diskUuid = "disk-1",
            relativePath = "2026/2026-11/IMG_20261129_100000.jpg",
            folderName = "20261120-北京旅游",
            thumbPath = "2026/2026-11/aa/thumb.webp",
            fileSize = 1024,
            createdAt = "2026-11-29T10:00:00",
            thumbUrl = "/api/media/thumbnail/7",
            rawUrl = "/api/media/raw/7",
            diskName = "冷备盘",
            isOnline = online,
            isAvailable = online,
        )
}

