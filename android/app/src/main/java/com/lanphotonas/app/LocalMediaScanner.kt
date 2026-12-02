package com.lanphotonas.app

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.lanphotonas.app.data.BACKUP_ERROR
import com.lanphotonas.app.data.BACKUP_PENDING
import com.lanphotonas.app.data.LocalMediaDao
import com.lanphotonas.app.data.LocalMediaEntity
import com.lanphotonas.app.data.IgnoredMediaDao
import com.lanphotonas.app.data.MEDIA_TYPE_IMAGE
import com.lanphotonas.app.data.MEDIA_TYPE_VIDEO
import com.lanphotonas.app.network.BackendApi
import com.lanphotonas.app.i18n.RuntimeI18n
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class LocalMediaItem(
    val uri: Uri,
    val mediaStoreId: Long,
    val mediaType: String,
    val fileName: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val dateTakenMillis: Long?,
    val dateModifiedMillis: Long?,
    val bucketName: String?,
    val durationMillis: Long?,
)

data class MediaSyncProgress(
    val phase: Phase,
    val processed: Int,
    val total: Int,
    val currentFileName: String? = null,
) {
    enum class Phase {
        SCANNING,
        HASHING,
        CHECKING_BACKEND,
        COMPLETED,
    }
}

data class MediaSyncResult(
    val scanned: Int,
    val hashesComputed: Int,
    val indexedMedia: List<LocalMediaEntity>,
    val backedUpHashes: Set<String>,
    val skippedFiles: List<String>,
)

class MediaPermissionRequired(
    val missingPermissions: List<String>,
) : SecurityException(
    RuntimeI18n.format(
        "permission.mediaMissing",
        "permissions" to missingPermissions.joinToString(),
    ),
)

class LocalMediaScanner(
    context: Context,
    private val backendApi: BackendApi,
    private val dao: LocalMediaDao,
    private val ignoredDao: IgnoredMediaDao,
) {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver
    private val syncMutex = Mutex()

    /**
     * Scans MediaStore and synchronizes confirmed backup state with the computer.
     * Hash reuse is keyed by URI + size + DATE_MODIFIED to avoid re-reading
     * large videos unless the underlying media changed.
     */
    suspend fun syncBackupState(
        baseUrl: String,
        includeImages: Boolean = true,
        includeVideos: Boolean = true,
        onProgress: (MediaSyncProgress) -> Unit = {},
    ): MediaSyncResult = syncMutex.withLock {
        val missing = MediaPermissions.missingPermissions(
            appContext,
            includeImages,
            includeVideos,
        )
        if (missing.isNotEmpty()) throw MediaPermissionRequired(missing)

        onProgress(MediaSyncProgress(MediaSyncProgress.Phase.SCANNING, 0, 0))
        val scanned = scanMediaStore(
            includeImages = includeImages,
            includeVideos = includeVideos,
            onProgress = onProgress,
        )
        val existingByUri = dao.getAllIndexedMedia().associateBy { it.uri }
        if (
            MediaPermissions.hasFullAccess(
                appContext,
                includeImages = includeImages,
                includeVideos = includeVideos,
            )
        ) {
            val scannedUris = scanned.mapTo(mutableSetOf()) { it.uri.toString() }
            val staleUris = existingByUri.keys.filterNot(scannedUris::contains)
            staleUris.chunked(500).forEach { dao.deleteIndexedRecords(it) }
        }
        val now = System.currentTimeMillis()
        val indexed = ArrayList<LocalMediaEntity>(scanned.size)
        val skipped = mutableListOf<String>()
        var hashesComputed = 0

        scanned.forEachIndexed { index, item ->
            onProgress(
                MediaSyncProgress(
                    phase = MediaSyncProgress.Phase.HASHING,
                    processed = index,
                    total = scanned.size,
                    currentFileName = item.fileName,
                ),
            )
            val existing = existingByUri[item.uri.toString()]
            val reusableHash = existing
                ?.takeIf {
                    it.fileSize == item.sizeBytes &&
                        it.dateModifiedMillis == item.dateModifiedMillis &&
                        !it.fileHash.isNullOrBlank()
                }
                ?.fileHash
            var hash: String? = reusableHash
            if (hash == null) {
                try {
                    hash = sha256(item.uri)
                    hashesComputed += 1
                } catch (error: IOException) {
                    skipped += "${item.fileName}: ${error.message.orEmpty()}"
                }
            }

            if (hash != null) {
                indexed += LocalMediaEntity(
                    uri = item.uri.toString(),
                    mediaStoreId = item.mediaStoreId,
                    mediaType = item.mediaType,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    fileSize = item.sizeBytes,
                    dateTakenMillis = item.dateTakenMillis,
                    dateModifiedMillis = item.dateModifiedMillis,
                    bucketName = item.bucketName,
                    durationMillis = item.durationMillis,
                    fileHash = hash,
                    backupState = existing?.backupState ?: BACKUP_PENDING,
                    lastSeenAtMillis = now,
                )
            } else {
                indexed += LocalMediaEntity(
                    uri = item.uri.toString(),
                    mediaStoreId = item.mediaStoreId,
                    mediaType = item.mediaType,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    fileSize = item.sizeBytes,
                    dateTakenMillis = item.dateTakenMillis,
                    dateModifiedMillis = item.dateModifiedMillis,
                    bucketName = item.bucketName,
                    durationMillis = item.durationMillis,
                    fileHash = null,
                    backupState = BACKUP_ERROR,
                    lastSeenAtMillis = now,
                )
            }

            if (indexed.size % INDEX_WRITE_BATCH == 0) {
                dao.upsertIndex(indexed.takeLast(INDEX_WRITE_BATCH))
            }
        }
        if (indexed.isNotEmpty()) dao.upsertIndex(indexed)

        val hashes = indexed.mapNotNull { it.fileHash }.distinct()
        val confirmed = linkedSetOf<String>()
        hashes.chunked(HASH_CHECK_BATCH_SIZE).forEachIndexed { batchIndex, batch ->
            coroutineContext.ensureActive()
            onProgress(
                MediaSyncProgress(
                    phase = MediaSyncProgress.Phase.CHECKING_BACKEND,
                    processed = batchIndex * HASH_CHECK_BATCH_SIZE,
                    total = hashes.size,
                ),
            )
            confirmed += backendApi.checkHashes(baseUrl, batch)
        }
        dao.applyBackendHashCheck(indexed, confirmed, now)
        onProgress(
            MediaSyncProgress(
                phase = MediaSyncProgress.Phase.COMPLETED,
                processed = indexed.size,
                total = indexed.size,
            ),
        )
        return MediaSyncResult(
            scanned = scanned.size,
            hashesComputed = hashesComputed,
            indexedMedia = indexed,
            backedUpHashes = confirmed,
            skippedFiles = skipped,
        )
    }

    suspend fun scanMediaStore(
        includeImages: Boolean = true,
        includeVideos: Boolean = true,
        onProgress: (MediaSyncProgress) -> Unit = {},
    ): List<LocalMediaItem> = withContext(Dispatchers.IO) {
        val results = mutableListOf<LocalMediaItem>()
        if (includeImages) {
            results += queryCollection(
                collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                mediaType = MEDIA_TYPE_IMAGE,
                includeDuration = false,
            )
        }
        onProgress(
            MediaSyncProgress(
                MediaSyncProgress.Phase.SCANNING,
                processed = results.size,
                total = results.size,
            ),
        )
        if (includeVideos) {
            results += queryCollection(
                collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                mediaType = MEDIA_TYPE_VIDEO,
                includeDuration = true,
            )
        }
        val ignoredUris = ignoredDao.getIgnoredUris().toHashSet()
        results
            .filterNot { it.uri.toString() in ignoredUris }
            .distinctBy { it.uri.toString() }
            .sortedByDescending { it.dateTakenMillis ?: it.dateModifiedMillis ?: 0L }
    }

    suspend fun sha256(uri: Uri): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(HASH_BUFFER_SIZE)
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        } ?: throw IOException("Cannot open media stream: $uri")
        digest.digest().joinToString(separator = "") { byte ->
            "%02x".format(byte.toInt() and 0xff)
        }
    }

    private fun queryCollection(
        collection: Uri,
        mediaType: String,
        includeDuration: Boolean,
    ): List<LocalMediaItem> {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.Images.ImageColumns.DATE_TAKEN)
            add(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
            if (includeDuration) add(MediaStore.Video.VideoColumns.DURATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.IS_PENDING)
            }
        }.toTypedArray()
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            """
            ${MediaStore.MediaColumns.SIZE} > 0
            AND ${MediaStore.MediaColumns.IS_PENDING} = 0
            AND (
                ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE 'DCIM/%'
                OR ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE 'Pictures/%'
            )
            """.trimIndent().replace("\n", " ")
        } else {
            """
            ${MediaStore.MediaColumns.SIZE} > 0
            AND (
                ${MediaStore.MediaColumns.DATA} LIKE '%/DCIM/%'
                OR ${MediaStore.MediaColumns.DATA} LIKE '%/Pictures/%'
            )
            """.trimIndent().replace("\n", " ")
        }
        val sortOrder =
            "${MediaStore.Images.ImageColumns.DATE_TAKEN} DESC, " +
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        val items = mutableListOf<LocalMediaItem>()
        try {
            resolver.query(collection, projection, selection, null, sortOrder)
                ?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val mimeColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val sizeColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val modifiedColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                    val addedColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    val takenColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.Images.ImageColumns.DATE_TAKEN)
                    val bucketColumn = cursor.getColumnIndexOrThrow(
                        MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
                    )
                    val durationColumn = if (includeDuration) {
                        cursor.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.DURATION)
                    } else {
                        -1
                    }

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idColumn)
                        val contentUri = ContentUris.withAppendedId(collection, id)
                        val dateTaken = cursor.getLongOrNull(takenColumn)
                            ?.let(::normalizeMediaStoreTimestamp)
                        val dateModified = cursor.getLongOrNull(modifiedColumn)
                            ?.let(::normalizeMediaStoreTimestamp)
                        val dateAdded = cursor.getLongOrNull(addedColumn)
                            ?.let(::normalizeMediaStoreTimestamp)
                        val effectiveModified = dateModified ?: dateAdded
                        items += LocalMediaItem(
                            uri = contentUri,
                            mediaStoreId = id,
                            mediaType = mediaType,
                            fileName = cursor.getString(nameColumn)
                                ?: "$mediaType-$id",
                            mimeType = cursor.getString(mimeColumn),
                            sizeBytes = cursor.getLong(sizeColumn).coerceAtLeast(0L),
                            dateTakenMillis = dateTaken
                                ?: effectiveModified
                                ?: System.currentTimeMillis(),
                            dateModifiedMillis = effectiveModified,
                            bucketName = cursor.getString(bucketColumn),
                            durationMillis = if (durationColumn >= 0) {
                                cursor.getLongOrNull(durationColumn)
                            } else {
                                null
                            },
                        )
                    }
                }
        } catch (error: SecurityException) {
            throw MediaPermissionRequired(
                MediaPermissions.missingPermissions(
                    appContext,
                    includeImages = mediaType == MEDIA_TYPE_IMAGE,
                    includeVideos = mediaType == MEDIA_TYPE_VIDEO,
                ),
            )
        }
        return items
    }

    companion object {
        private const val HASH_BUFFER_SIZE = 1024 * 1024
        private const val HASH_CHECK_BATCH_SIZE = 500
        private const val INDEX_WRITE_BATCH = 20

        private fun android.database.Cursor.getLongOrNull(index: Int): Long? =
            if (index < 0 || isNull(index)) null else getLong(index)

        private fun normalizeMediaStoreTimestamp(value: Long): Long? {
            if (value <= 0L) return null
            return if (value < 100_000_000_000L) value * 1_000L else value
        }
    }
}

object MediaPermissions {
    fun requiredPermissions(
        includeImages: Boolean,
        includeVideos: Boolean,
    ): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return buildList {
            if (includeImages) add(Manifest.permission.READ_MEDIA_IMAGES)
            if (includeVideos) add(Manifest.permission.READ_MEDIA_VIDEO)
        }
    }

    fun missingPermissions(
        context: Context,
        includeImages: Boolean,
        includeVideos: Boolean,
    ): List<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPartialAccess =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                    ) == PackageManager.PERMISSION_GRANTED
            return requiredPermissions(includeImages, includeVideos).filter { permission ->
                !hasPartialAccess &&
                    ContextCompat.checkSelfPermission(context, permission) !=
                    PackageManager.PERMISSION_GRANTED
            }
        }
        return requiredPermissions(includeImages, includeVideos).filter {
            ContextCompat.checkSelfPermission(context, it) !=
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasFullAccess(
        context: Context,
        includeImages: Boolean,
        includeVideos: Boolean,
    ): Boolean = requiredPermissions(includeImages, includeVideos).all {
        ContextCompat.checkSelfPermission(context, it) ==
            PackageManager.PERMISSION_GRANTED
    }
}

