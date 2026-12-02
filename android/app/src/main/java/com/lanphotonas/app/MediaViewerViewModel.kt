package com.lanphotonas.app

import android.app.Application
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lanphotonas.app.data.BACKUP_BACKED_UP
import com.lanphotonas.app.data.LocalMediaEntity
import com.lanphotonas.app.ui.UnifiedMedia
import com.lanphotonas.app.i18n.RuntimeI18n
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class MediaPreviewSource(
    val resolvedLocalUri: Uri?,
    val remoteRawUrl: String?,
) {
    val isLocalAvailable: Boolean
        get() = resolvedLocalUri != null
}

@Immutable
data class MediaViewerUiState(
    val previewByKey: Map<String, MediaPreviewSource> = emptyMap(),
    val checkingKeys: Set<String> = emptySet(),
    val downloadingKey: String? = null,
    val downloadProgress: Float? = null,
    val message: String = "",
    val messageToken: Long = 0L,
    val error: String = "",
)

class MediaViewerViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as LanPhotoApplication).container
    private val dao = container.database.localMediaDao()
    private val resolver = application.contentResolver
    private val downloader = container.mediaDownloader

    private val _uiState = MutableStateFlow(MediaViewerUiState())
    val uiState: StateFlow<MediaViewerUiState> = _uiState.asStateFlow()

    fun preparePreview(media: UnifiedMedia) {
        if (media.key in _uiState.value.checkingKeys) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    checkingKeys = it.checkingKeys + media.key,
                    error = "",
                )
            }
            try {
                val localUri = resolveLocalUri(
                    localUriStr = media.localUri,
                    fileHash = media.fileHash,
                    fileName = media.fileName,
                    fileSize = media.fileSize,
                )
                _uiState.update {
                    it.copy(
                        previewByKey = it.previewByKey + (
                            media.key to MediaPreviewSource(
                                resolvedLocalUri = localUri,
                                remoteRawUrl = media.rawUrl,
                            )
                            ),
                    )
                }
            } finally {
                _uiState.update {
                    it.copy(checkingKeys = it.checkingKeys - media.key)
                }
            }
        }
    }

    suspend fun resolveLocalUri(
        localUriStr: String?,
        fileHash: String?,
        fileName: String,
        fileSize: Long,
    ): Uri? = withContext(Dispatchers.IO) {
        // Priority 1: the media object already points at an accessible local
        // MediaStore row. This avoids hashing or scanning the gallery again.
        localUriStr
            ?.takeIf(String::isNotBlank)
            ?.let(Uri::parse)
            ?.takeIf(::isReadableContentUri)
            ?.let { return@withContext it }

        // Priority 2: Room's indexed hash/name+size lookup.
        if (!fileHash.isNullOrBlank()) {
            val hashMatch = dao.findLocalMediaByHash(fileHash.lowercase())
            if (hashMatch != null) {
                val uri = Uri.parse(hashMatch.uri)
                if (isReadableContentUri(uri)) {
                    return@withContext uri
                }
                dao.deleteIndexedRecords(listOf(hashMatch.uri))
            }
        }
        val nameSizeMatch = dao.findLocalMediaByNameAndSize(fileName, fileSize)
        if (nameSizeMatch != null) {
            val uri = Uri.parse(nameSizeMatch.uri)
            if (isReadableContentUri(uri)) {
                return@withContext uri
            }
            dao.deleteIndexedRecords(listOf(nameSizeMatch.uri))
        }

        // Priority 3: use MediaStore's indexed DISPLAY_NAME + SIZE columns.
        // Never enumerate and hash the entire gallery.
        queryMediaStoreByNameAndSize(fileName, fileSize)
    }

    fun download(media: UnifiedMedia) {
        val remote = media.remote ?: return
        if (
            _uiState.value.downloadingKey != null ||
            !media.isAvailable ||
            remote.storageType == "external_disk" && !remote.isOnline
        ) {
            return
        }
        viewModelScope.launch {
            val existingUri = resolveLocalUri(
                localUriStr = media.localUri,
                fileHash = media.fileHash,
                fileName = media.fileName,
                fileSize = media.fileSize,
            )
            if (existingUri != null) {
                updatePreviewSource(media, existingUri)
                    showMessage(RuntimeI18n.get("media.localExists"))
                return@launch
            }

            _uiState.update {
                it.copy(
                    downloadingKey = media.key,
                    downloadProgress = 0f,
                    error = "",
                )
            }
            try {
                var lastPercent = -1
                val savedUri = downloader.download(
                    baseUrl = container.connectionManager.endpoint.value?.baseUrl.orEmpty(),
                    media = remote,
                ) { downloaded, total ->
                    if (total > 0L) {
                        val progress = (
                            downloaded.toFloat() / total.toFloat()
                            ).coerceIn(0f, 1f)
                        val percent = (progress * 100f).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            _uiState.update {
                                it.copy(downloadProgress = progress)
                            }
                        }
                    }
                }

                withContext(Dispatchers.IO) {
                    val savedAt = System.currentTimeMillis()
                    val localEntity = LocalMediaEntity(
                        uri = savedUri.toString(),
                        mediaStoreId = savedUri.lastPathSegment
                            ?.toLongOrNull()
                            ?: 0L,
                        mediaType = media.mediaType,
                        fileName = media.fileName,
                        mimeType = resolver.getType(savedUri),
                        fileSize = media.fileSize,
                        dateTakenMillis = media.takenAtMillis,
                        dateModifiedMillis = savedAt,
                        bucketName = "LanPhotoNAS",
                        durationMillis = remote.duration
                            .takeIf { it > 0.0 }
                            ?.times(1_000)
                            ?.toLong(),
                        fileHash = media.fileHash.lowercase(),
                        backupState = BACKUP_BACKED_UP,
                        lastSeenAtMillis = savedAt,
                    )
                    dao.markUploadedBackedUp(localEntity, savedAt)
                }
                updatePreviewSource(media, savedUri)
                    showMessage(RuntimeI18n.get("media.savedGallery"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(error = error.message ?: RuntimeI18n.get("media.downloadFailed"))
                }
            } finally {
                _uiState.update {
                    it.copy(
                        downloadingKey = null,
                        downloadProgress = null,
                    )
                }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = "", messageToken = 0L) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = "") }
    }

    private fun updatePreviewSource(media: UnifiedMedia, localUri: Uri) {
        _uiState.update {
            it.copy(
                previewByKey = it.previewByKey + (
                    media.key to MediaPreviewSource(
                        resolvedLocalUri = localUri,
                        remoteRawUrl = media.rawUrl,
                    )
                    ),
            )
        }
    }

    private fun queryMediaStoreByNameAndSize(
        fileName: String,
        fileSize: Long,
    ): Uri? {
        val selection =
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                "${MediaStore.MediaColumns.SIZE} = ?"
        val arguments = arrayOf(fileName, fileSize.toString())
        val collections = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        )
        for (collection in collections) {
            val uri = runCatching {
                resolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    selection,
                    arguments,
                    "${MediaStore.MediaColumns.DATE_ADDED} DESC",
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) {
                        null
                    } else {
                        ContentUris.withAppendedId(
                            collection,
                            cursor.getLong(0),
                        )
                    }
                }
            }.getOrNull()
            if (uri != null && isReadableContentUri(uri)) {
                return uri
            }
        }
        return null
    }

    private fun isReadableContentUri(uri: Uri): Boolean {
        if (uri.scheme != "content") return false
        return runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { true } == true
        }.getOrDefault(false)
    }

    private fun showMessage(message: String) {
        _uiState.update {
            it.copy(
                message = message,
                messageToken = System.currentTimeMillis(),
            )
        }
    }
}
