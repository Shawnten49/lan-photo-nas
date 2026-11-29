package com.lanphotonas.app.upload

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.lanphotonas.app.network.AuthStore
import java.util.UUID
import java.util.concurrent.TimeUnit

class UploadScheduler(
    context: Context,
    private val authStore: AuthStore,
    private val workManager: WorkManager = WorkManager.getInstance(context),
) {
    fun enqueue(
        source: com.lanphotonas.app.UploadSource,
        baseUrl: String,
        replaceExisting: Boolean = false,
        roundId: String? = null,
    ): UUID {
        val accountId = requireNotNull(authStore.session.value?.user?.id) {
            "Cannot enqueue an upload without a signed-in account"
        }
        val requestBuilder = OneTimeWorkRequestBuilder<ChunkedUploadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setInputData(
                workDataOf(
                    ChunkedUploadWorker.KEY_BASE_URL to baseUrl,
                    ChunkedUploadWorker.KEY_CONTENT_URI to source.contentUri,
                    ChunkedUploadWorker.KEY_FILE_NAME to source.fileName,
                    ChunkedUploadWorker.KEY_TOTAL_SIZE to source.totalSize,
                    ChunkedUploadWorker.KEY_MIME_TYPE to source.mimeType,
                    ChunkedUploadWorker.KEY_FILE_HASH to source.fileHash,
                    ChunkedUploadWorker.KEY_TAKEN_AT to
                        (source.takenAtMillis ?: -1L),
                    ChunkedUploadWorker.KEY_ACCOUNT_ID to accountId,
                ),
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30,
                TimeUnit.SECONDS,
            )
            .addTag(TAG_UPLOAD)
            .addTag("${TAG_ACCOUNT_PREFIX}$accountId")
            .addTag("upload_hash_${source.fileHash.lowercase()}")
        roundId?.let { requestBuilder.addTag("$TAG_UPLOAD_ROUND$it") }
        val workRequest = requestBuilder.build()
        val uniqueName =
            "lanphoto_upload_${accountId}_${source.fileHash.lowercase()}"
        workManager.enqueueUniqueWork(
            uniqueName,
            if (replaceExisting) {
                ExistingWorkPolicy.REPLACE
            } else {
                ExistingWorkPolicy.APPEND_OR_REPLACE
            },
            workRequest,
        )
        return workRequest.id
    }

    companion object {
        const val TAG_UPLOAD = "lanphoto_media_upload"
        const val TAG_UPLOAD_ROUND = "lanphoto_upload_round_"
        const val TAG_ACCOUNT_PREFIX = "lanphoto_account_"
    }
}

