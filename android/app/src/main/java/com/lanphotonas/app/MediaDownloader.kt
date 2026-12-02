package com.lanphotonas.app

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.lanphotonas.app.network.LanPhotoApiException
import com.lanphotonas.app.i18n.RuntimeI18n
import com.lanphotonas.app.network.MediaItemDto
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class MediaDownloader(
    context: Context,
    private val client: OkHttpClient = OkHttpClient(),
) {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver

    suspend fun download(
        baseUrl: String,
        media: MediaItemDto,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Uri = withContext(Dispatchers.IO) {
    require(media.rawUrl.isNotBlank()) { RuntimeI18n.get("media.noRawUrl") }
        val url = resolveUrl(baseUrl, media.rawUrl)
        val response = client.newCall(Request.Builder().url(url).get().build()).execute()
        response.use {
            if (!response.isSuccessful) {
                val errorBody = response.body?.string().orEmpty()
                throw LanPhotoApiException(
                    response.code,
                    errorBody,
                    parseErrorMessage(response.code, errorBody),
                )
            }
            val body = response.body
        ?: throw IOException(RuntimeI18n.get("media.downloadEmpty"))
            val total = body.contentLength().takeIf { it > 0L } ?: media.fileSize
            val mimeType = inferMimeType(media.fileName, media.mediaType)
            val fileName = safeFileName(media.fileName)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                downloadWithScopedStorage(
                    mediaType = media.mediaType,
                    fileName = fileName,
                    mimeType = mimeType,
                    stream = body.byteStream(),
                    totalBytes = total,
                    onProgress = onProgress,
                )
            } else {
                downloadToLegacyGallery(
                    mediaType = media.mediaType,
                    fileName = fileName,
                    mimeType = mimeType,
                    stream = body.byteStream(),
                    totalBytes = total,
                    onProgress = onProgress,
                )
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun downloadWithScopedStorage(
        mediaType: String,
        fileName: String,
        mimeType: String,
        stream: java.io.InputStream,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ): Uri {
        val isVideo = mediaType == "video"
        val collection = if (isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                if (isVideo) {
                    "${Environment.DIRECTORY_MOVIES}/LanPhotoNAS"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/LanPhotoNAS"
                },
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
        ?: throw IOException(RuntimeI18n.get("media.cannotCreateRecord"))
        try {
            resolver.openOutputStream(uri, "w")?.use { output ->
                copyWithProgress(stream, output, totalBytes, onProgress)
    } ?: throw IOException(RuntimeI18n.get("media.cannotOpenOutput"))
            resolver.update(
                uri,
                ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                },
                null,
                null,
            )
            return uri
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }

    @Suppress("DEPRECATION")
    private fun downloadToLegacyGallery(
        mediaType: String,
        fileName: String,
        mimeType: String,
        stream: java.io.InputStream,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ): Uri {
        if (
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
        throw SecurityException(RuntimeI18n.get("media.writePermission"))
        }
        val directoryName = if (mediaType == "video") {
            Environment.DIRECTORY_MOVIES
        } else {
            Environment.DIRECTORY_PICTURES
        }
        val directory = File(
            Environment.getExternalStoragePublicDirectory(directoryName),
            "LanPhotoNAS",
        ).apply { mkdirs() }
        var target = File(directory, fileName)
        var suffix = 1
        while (target.exists()) {
            val dot = fileName.lastIndexOf('.')
            val stem = if (dot > 0) fileName.substring(0, dot) else fileName
            val extension = if (dot > 0) fileName.substring(dot) else ""
            target = File(directory, "$stem (${suffix++})$extension")
        }
        FileOutputStream(target).use { output ->
            copyWithProgress(stream, output, totalBytes, onProgress)
        }
        var scannedUri: Uri? = null
        MediaScannerConnection.scanFile(
            appContext,
            arrayOf(target.absolutePath),
            arrayOf(mimeType),
        ) { _, uri -> scannedUri = uri }
        return Uri.fromFile(target)
    }

    private fun copyWithProgress(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ) {
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var downloaded = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            output.write(buffer, 0, read)
            downloaded += read
            onProgress(downloaded, totalBytes)
        }
        output.flush()
    }

    companion object {
        private const val COPY_BUFFER_SIZE = 1024 * 1024

        private fun resolveUrl(baseUrl: String, path: String): String {
            if (path.startsWith("http://") || path.startsWith("https://")) return path
            return "${baseUrl.trimEnd('/')}/${path.trimStart('/')}"
        }

        private fun safeFileName(value: String): String {
            val name = value.substringAfterLast('/').replace("\u0000", "").trim()
                .ifBlank { "LanPhotoNAS-media" }
            val encoded = name.encodeToByteArray()
            return if (encoded.size <= 180) {
                name
            } else {
                encoded.copyOf(180).decodeToString()
            }
        }

        private fun inferMimeType(fileName: String, mediaType: String): String {
            return when (fileName.substringAfterLast('.', "").lowercase()) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "heic" -> "image/heic"
                "heif" -> "image/heif"
                "gif" -> "image/gif"
                "mp4" -> "video/mp4"
                "mov" -> "video/quicktime"
                "m4v" -> "video/x-m4v"
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                else -> if (mediaType == "video") "video/mp4" else "image/jpeg"
            }
        }

        private fun parseErrorMessage(statusCode: Int, body: String): String {
            val json = runCatching { JSONObject(body) }.getOrNull()
            val detail = json?.optString("detail").orEmpty()
            if (detail.isNotBlank()) return detail
            if (json?.optString("error") == "disk_offline") {
                return RuntimeI18n.format(
                    "media.diskNotConnected",
                    "name" to json.optString("disk_name"),
                )
            }
        return RuntimeI18n.format(
            "media.downloadFailedHttp",
            "status" to statusCode,
        )
        }
    }
}

