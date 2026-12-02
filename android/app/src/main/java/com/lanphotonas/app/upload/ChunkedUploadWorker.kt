package com.lanphotonas.app.upload

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lanphotonas.app.ChunkUploadProgress
import com.lanphotonas.app.LanPhotoApplication
import com.lanphotonas.app.LicenseRequiredUploadException
import com.lanphotonas.app.MainActivity
import com.lanphotonas.app.PermanentUploadException
import com.lanphotonas.app.R
import com.lanphotonas.app.RetryableUploadException
import com.lanphotonas.app.UploadSource
import com.lanphotonas.app.data.BACKUP_PENDING
import com.lanphotonas.app.data.LocalMediaEntity
import com.lanphotonas.app.data.MEDIA_TYPE_IMAGE
import com.lanphotonas.app.data.MEDIA_TYPE_VIDEO
import com.lanphotonas.app.network.LanPhotoApiException
import com.lanphotonas.app.i18n.RuntimeI18n
import java.io.IOException
import kotlinx.coroutines.CancellationException

class ChunkedUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    private val container = (applicationContext as LanPhotoApplication).container
    private val notificationManager =
        applicationContext.getSystemService(NotificationManager::class.java)
    private var lastNotifiedPercent = -1

    override suspend fun getForegroundInfo(): ForegroundInfo =
        createForegroundInfo(0f)

    override suspend fun doWork(): Result {
        val source = inputData.toUploadSource() ?: return Result.failure(
            workDataOf(KEY_ERROR to RuntimeI18n.get("upload.missingParams")),
        )
        val baseUrl = inputData.getString(KEY_BASE_URL)
            ?.takeIf { it.isNotBlank() }
            ?: return Result.failure(
                workDataOf(KEY_ERROR to RuntimeI18n.get("upload.missingServer")),
            )
        val accountId = inputData.getLong(KEY_ACCOUNT_ID, -1L)
        val currentAccountId = container.authStore.session.value?.user?.id ?: -1L
        if (accountId <= 0L || accountId != currentAccountId) {
            return Result.failure(
                workDataOf(KEY_ERROR to RuntimeI18n.get("upload.accountChanged")),
            )
        }

        try {
            setForeground(createForegroundInfo(0f))
            val outcome = container.uploader.upload(
                baseUrl = baseUrl,
                source = source,
            ) { progress ->
                publishProgress(progress)
            }

            val indexed = container.database.localMediaDao()
                .findIndexedMedia(source.contentUri)
                ?: LocalMediaEntity(
                    uri = source.contentUri,
                    mediaStoreId = Uri.parse(source.contentUri)
                        .lastPathSegment
                        ?.toLongOrNull()
                        ?: 0L,
                    mediaType = if (source.mimeType?.startsWith("video/") == true) {
                        MEDIA_TYPE_VIDEO
                    } else {
                        MEDIA_TYPE_IMAGE
                    },
                    fileName = source.fileName,
                    mimeType = source.mimeType,
                    fileSize = source.totalSize,
                    dateTakenMillis = source.takenAtMillis,
                    dateModifiedMillis = null,
                    bucketName = null,
                    durationMillis = null,
                    fileHash = source.fileHash.lowercase(),
                    backupState = BACKUP_PENDING,
                    lastSeenAtMillis = System.currentTimeMillis(),
                )
            container.database.localMediaDao().markUploadedBackedUp(
                uploaded = indexed.copy(
                    fileHash = source.fileHash.lowercase(),
                    fileSize = source.totalSize,
                ),
                uploadedAtMillis = System.currentTimeMillis(),
            )
            return Result.success(
                workDataOf(
                    KEY_MEDIA_ID to outcome.mediaId,
                    KEY_INSTANT_COMPLETED to outcome.instantCompleted,
                    KEY_FILE_HASH to outcome.fileHash,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (retryable: RetryableUploadException) {
            return Result.retry()
        } catch (io: IOException) {
            return Result.retry()
        } catch (api: LanPhotoApiException) {
            return if (api.statusCode >= 500 || api.statusCode in setOf(408, 425, 429)) {
                Result.retry()
            } else {
                Result.failure(workDataOf(KEY_ERROR to api.message))
            }
        } catch (license: LicenseRequiredUploadException) {
            return Result.failure(
                workDataOf(
                    KEY_ERROR to LICENSE_REQUIRED_MESSAGE,
                    KEY_ERROR_CODE to (license.errorCode ?: "license_required"),
                    KEY_LICENSE_REQUIRED to true,
                ),
            )
        } catch (permanent: PermanentUploadException) {
            return Result.failure(workDataOf(KEY_ERROR to permanent.message))
        } catch (error: Exception) {
            return Result.failure(
                workDataOf(
                    KEY_ERROR to
                        (error.message ?: error.javaClass.simpleName),
                ),
            )
        }
    }

    private fun publishProgress(progress: ChunkUploadProgress) {
        val percent = (progress.percent * 100).toInt().coerceIn(0, 100)
        if (percent == lastNotifiedPercent && progress.phase != ChunkUploadProgress.Phase.COMPLETED) {
            return
        }
        lastNotifiedPercent = percent
        setProgressAsync(
            workDataOf(
                KEY_PROGRESS_PERCENT to percent,
                KEY_UPLOADED_CHUNKS to progress.uploadedChunks,
                KEY_TOTAL_CHUNKS to progress.totalChunks,
                KEY_UPLOADED_BYTES to progress.uploadedBytes,
                KEY_TOTAL_BYTES to progress.totalBytes,
                KEY_PHASE to progress.phase.name,
            ),
        )
        val notification = buildNotification(
            progress = percent,
            fileName = inputData.getString(KEY_FILE_NAME).orEmpty(),
        )
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    applicationContext,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                NotificationManagerCompat.from(applicationContext).notify(
                    NOTIFICATION_ID,
                    notification,
                )
            }
        } catch (_: SecurityException) {
            // Upload continues even if the user hid the notification.
        }
    }

    private fun createForegroundInfo(progress: Float): ForegroundInfo {
        ensureNotificationChannel()
        val notification = buildNotification(
            progress = (progress * 100).toInt().coerceIn(0, 100),
            fileName = inputData.getString(KEY_FILE_NAME).orEmpty(),
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(
        progress: Int,
        fileName: String,
    ): android.app.Notification {
        val openApp = PendingIntent.getActivity(
            applicationContext,
            0,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_upload)
            .setContentTitle(
                applicationContext.getString(R.string.upload_notification_title),
            )
            .setContentText(fileName.ifBlank { RuntimeI18n.get("upload.preparingChunks") })
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, progress <= 0)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.upload_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description =
                    applicationContext.getString(R.string.upload_channel_description)
                setShowBadge(false)
            },
        )
    }

    private fun androidx.work.Data.toUploadSource(): UploadSource? {
        val uri = getString(KEY_CONTENT_URI) ?: return null
        val fileName = getString(KEY_FILE_NAME) ?: return null
        val totalSize = getLong(KEY_TOTAL_SIZE, -1L)
        val fileHash = getString(KEY_FILE_HASH) ?: return null
        if (totalSize <= 0L) return null
        return UploadSource(
            contentUri = uri,
            fileName = fileName,
            totalSize = totalSize,
            mimeType = getString(KEY_MIME_TYPE),
            fileHash = fileHash,
            takenAtMillis = getLong(KEY_TAKEN_AT, -1L).takeIf { it > 0L },
        )
    }

    companion object {
        const val KEY_BASE_URL = "base_url"
        const val KEY_CONTENT_URI = "content_uri"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_TOTAL_SIZE = "total_size"
        const val KEY_MIME_TYPE = "mime_type"
        const val KEY_FILE_HASH = "file_hash"
        const val KEY_TAKEN_AT = "taken_at"
        const val KEY_PROGRESS_PERCENT = "progress_percent"
        const val KEY_UPLOADED_CHUNKS = "uploaded_chunks"
        const val KEY_TOTAL_CHUNKS = "total_chunks"
        const val KEY_UPLOADED_BYTES = "uploaded_bytes"
        const val KEY_TOTAL_BYTES = "total_bytes"
        const val KEY_PHASE = "phase"
        const val KEY_MEDIA_ID = "media_id"
        const val KEY_INSTANT_COMPLETED = "instant_completed"
        const val KEY_ERROR = "error"
        const val KEY_ERROR_CODE = "error_code"
        const val KEY_LICENSE_REQUIRED = "license_required"
        const val KEY_ACCOUNT_ID = "account_id"
        val LICENSE_REQUIRED_MESSAGE: String
            get() = RuntimeI18n.get("license.trialPrompt")

        private const val CHANNEL_ID = "lanphoto_uploads"
        private const val NOTIFICATION_ID = 4102
    }
}

