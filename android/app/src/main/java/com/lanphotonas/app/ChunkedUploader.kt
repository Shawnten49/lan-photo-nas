package com.lanphotonas.app

import android.net.Uri
import com.lanphotonas.app.network.BackendApi
import com.lanphotonas.app.network.LanPhotoApiException
import com.lanphotonas.app.network.UploadInitRequest
import com.lanphotonas.app.i18n.RuntimeI18n
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class UploadSource(
    val contentUri: String,
    val fileName: String,
    val totalSize: Long,
    val mimeType: String?,
    val fileHash: String,
    val takenAtMillis: Long?,
)

data class ChunkUploadProgress(
    val phase: Phase,
    val uploadedChunks: Int,
    val totalChunks: Int,
    val uploadedBytes: Long,
    val totalBytes: Long,
) {
    enum class Phase {
        INITIALIZING,
        UPLOADING,
        MERGING,
        COMPLETED,
    }

    val percent: Float
        get() = if (totalBytes <= 0L) {
            0f
        } else {
            (uploadedBytes.toDouble() / totalBytes.toDouble())
                .coerceIn(0.0, 1.0)
                .toFloat()
        }
}

data class UploadOutcome(
    val mediaId: Long,
    val fileHash: String,
    val taskId: String?,
    val instantCompleted: Boolean,
)

class RetryableUploadException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class PermanentUploadException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class LicenseRequiredUploadException(
    message: String,
    val errorCode: String?,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Uploads one media item using three concurrent chunk requests.
 *
 * Resuming is server-driven: every invocation starts with /upload/init and
 * skips chunk indices returned by upload_tasks.uploaded_chunks. WorkManager can
 * therefore restart this class in a new process without local task state.
 */
class ChunkedUploader(
    private val api: BackendApi,
    private val chunkSize: Int = DEFAULT_CHUNK_SIZE,
    private val concurrency: Int = DEFAULT_CONCURRENCY,
) {
    init {
        require(chunkSize > 0) { "chunkSize must be positive" }
        require(concurrency > 0) { "concurrency must be positive" }
    }

    suspend fun upload(
        baseUrl: String,
        source: UploadSource,
        onProgress: (ChunkUploadProgress) -> Unit = {},
    ): UploadOutcome = withContext(Dispatchers.IO) {
        validateSource(source)
        val totalChunksLong =
            (source.totalSize + chunkSize.toLong() - 1L) / chunkSize.toLong()
        require(totalChunksLong <= Int.MAX_VALUE) {
            RuntimeI18n.get("upload.chunkLimit")
        }
        val totalChunks = totalChunksLong.toInt()
        val progressMutex = Mutex()
        suspend fun reportProgress(progress: ChunkUploadProgress) {
            progressMutex.withLock { onProgress(progress) }
        }

        reportProgress(
            ChunkUploadProgress(
                phase = ChunkUploadProgress.Phase.INITIALIZING,
                uploadedChunks = 0,
                totalChunks = totalChunks,
                uploadedBytes = 0,
                totalBytes = source.totalSize,
            ),
        )

        val initialized = retry(
            operation = RuntimeI18n.get("upload.initializing"),
            retryCount = INIT_RETRY_COUNT,
        ) {
            api.initializeUpload(
                baseUrl,
                UploadInitRequest(
                    fileHash = source.fileHash,
                    fileName = source.fileName,
                    totalSize = source.totalSize,
                    chunkSize = chunkSize,
                    takenAtMillis = source.takenAtMillis,
                ),
            )
        }

        if (initialized.status == "instant_completed") {
            val mediaId = initialized.mediaId
                ?: throw PermanentUploadException(RuntimeI18n.get("upload.instantMissingMedia"))
            reportProgress(
                ChunkUploadProgress(
                    phase = ChunkUploadProgress.Phase.COMPLETED,
                    uploadedChunks = totalChunks,
                    totalChunks = totalChunks,
                    uploadedBytes = source.totalSize,
                    totalBytes = source.totalSize,
                ),
            )
            return@withContext UploadOutcome(
                mediaId = mediaId,
                fileHash = source.fileHash,
                taskId = null,
                instantCompleted = true,
            )
        }

        if (initialized.status !in setOf("created", "resuming")) {
            throw PermanentUploadException(
                RuntimeI18n.format("upload.unknownInit", "status" to initialized.status),
            )
        }
        val taskId = initialized.taskId
            ?: throw PermanentUploadException(RuntimeI18n.get("upload.missingTask"))
        val alreadyUploaded = initialized.uploadedChunks
            .filter { it in 0 until totalChunks }
        val missingChunks = (0 until totalChunks).filterNot(alreadyUploaded::contains)
        val uploadedCount = AtomicInteger(alreadyUploaded.size)
        val uploadedBytes = AtomicLong(
            alreadyUploaded.sumOf { chunkIndex ->
                chunkLength(
                    totalSize = source.totalSize,
                    chunkIndex = chunkIndex,
                )
            },
        )

        suspend fun emitUploading() {
            reportProgress(
                ChunkUploadProgress(
                    phase = ChunkUploadProgress.Phase.UPLOADING,
                    uploadedChunks = uploadedCount.get(),
                    totalChunks = totalChunks,
                    uploadedBytes = uploadedBytes.get(),
                    totalBytes = source.totalSize,
                ),
            )
        }

        emitUploading()
        val semaphore = Semaphore(concurrency)
        coroutineScope {
            missingChunks
                .map { chunkIndex ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            coroutineContext.ensureActive()
                            val offset = chunkIndex.toLong() * chunkSize.toLong()
                            val length = chunkLength(
                                totalSize = source.totalSize,
                                chunkIndex = chunkIndex,
                            )
                            retry(
                                operation = RuntimeI18n.format(
                                    "upload.chunkOperation",
                                    "index" to chunkIndex,
                                ),
                                retryCount = CHUNK_RETRY_COUNT,
                            ) {
                                api.uploadChunk(
                                    baseUrl = baseUrl,
                                    taskId = taskId,
                                    chunkIndex = chunkIndex,
                                    contentUri = Uri.parse(source.contentUri),
                                    offset = offset,
                                    length = length,
                                    mimeType = source.mimeType,
                                )
                            }
                            uploadedCount.incrementAndGet()
                            uploadedBytes.addAndGet(length)
                            emitUploading()
                        }
                    }
                }
                .awaitAll()
        }

        coroutineContext.ensureActive()
        reportProgress(
            ChunkUploadProgress(
                phase = ChunkUploadProgress.Phase.MERGING,
                uploadedChunks = totalChunks,
                totalChunks = totalChunks,
                uploadedBytes = source.totalSize,
                totalBytes = source.totalSize,
            ),
        )
        val completed = retry(
            operation = RuntimeI18n.get("upload.mergeOperation"),
            retryCount = COMPLETE_RETRY_COUNT,
        ) {
            api.completeUpload(baseUrl, taskId)
        }
        if (!completed.fileHash.equals(source.fileHash, ignoreCase = true)) {
            throw PermanentUploadException(RuntimeI18n.get("upload.hashMismatch"))
        }
        reportProgress(
            ChunkUploadProgress(
                phase = ChunkUploadProgress.Phase.COMPLETED,
                uploadedChunks = totalChunks,
                totalChunks = totalChunks,
                uploadedBytes = source.totalSize,
                totalBytes = source.totalSize,
            ),
        )
        UploadOutcome(
            mediaId = completed.mediaId,
            fileHash = source.fileHash.lowercase(),
            taskId = taskId,
            instantCompleted = false,
        )
    }

    private fun chunkLength(totalSize: Long, chunkIndex: Int): Long {
        val offset = chunkIndex.toLong() * chunkSize.toLong()
        return min(chunkSize.toLong(), totalSize - offset).coerceAtLeast(0L)
    }

    private suspend fun <T> retry(
        operation: String,
        retryCount: Int,
        block: suspend CoroutineScope.() -> T,
    ): T {
        var attempt = 0
        while (true) {
            try {
                return coroutineScope(block)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                val retryable = error.isRetryable()
                if (!retryable || attempt >= retryCount) {
                    when {
                        error is LanPhotoApiException &&
                            error.statusCode == 402 ->
                            throw LicenseRequiredUploadException(
                                error.message ?: RuntimeI18n.get("upload.proRequired"),
                                error.errorCode,
                                error,
                            )
                        retryable -> throw RetryableUploadException(
                            RuntimeI18n.format(
                                "upload.networkRetryExhausted",
                                "operation" to operation,
                                "error" to error.message.orEmpty(),
                            ),
                            error,
                        )
                        error is LanPhotoApiException -> throw PermanentUploadException(
                            error.message ?: RuntimeI18n.format(
                                "upload.operationFailed",
                                "operation" to operation,
                                "error" to "",
                            ),
                            error,
                        )
                        else -> throw PermanentUploadException(
                            RuntimeI18n.format(
                                "upload.operationFailed",
                                "operation" to operation,
                                "error" to error.message.orEmpty(),
                            ),
                            error,
                        )
                    }
                }
                val backoff = retryDelayMillis(attempt)
                delay(backoff)
                attempt += 1
            }
        }
    }

    private fun Throwable.isRetryable(): Boolean = when (this) {
        is IOException -> true
        is LanPhotoApiException -> statusCode in RETRYABLE_HTTP_CODES ||
            statusCode >= 500
        else -> false
    }

    private fun retryDelayMillis(attempt: Int): Long {
        val exponent = 1L shl attempt.coerceAtMost(4)
        return (BASE_RETRY_DELAY_MS * exponent) +
            Random.nextLong(0L, RETRY_JITTER_MS)
    }

    private fun validateSource(source: UploadSource) {
        require(source.totalSize > 0L) { "totalSize must be positive" }
        require(source.fileName.isNotBlank()) { "fileName cannot be blank" }
        require(source.fileName == source.fileName.substringAfterLast('/')) {
            "fileName must not contain a path"
        }
        require(SHA256_REGEX.matches(source.fileHash)) {
            "fileHash must be a 64-character SHA-256 hex string"
        }
        Uri.parse(source.contentUri).also {
            require(it.scheme == "content") {
                "contentUri must use the content:// scheme"
            }
        }
    }

    companion object {
        const val DEFAULT_CHUNK_SIZE = 4 * 1024 * 1024
        const val DEFAULT_CONCURRENCY = 3
        private const val INIT_RETRY_COUNT = 1
        // One request timeout immediately hands control back to WorkManager.
        private const val CHUNK_RETRY_COUNT = 0
        private const val COMPLETE_RETRY_COUNT = 1
        private const val BASE_RETRY_DELAY_MS = 1_000L
        private const val RETRY_JITTER_MS = 350L
        private val RETRYABLE_HTTP_CODES = setOf(408, 425, 429)
        private val SHA256_REGEX = Regex("^[a-fA-F0-9]{64}$")
    }
}

