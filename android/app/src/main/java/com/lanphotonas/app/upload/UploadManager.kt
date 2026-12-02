package com.lanphotonas.app.upload

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.lanphotonas.app.UploadSource
import com.lanphotonas.app.data.IgnoredMediaDao
import com.lanphotonas.app.data.IgnoredMediaEntity
import com.lanphotonas.app.data.LocalMediaDao
import com.lanphotonas.app.data.LocalMediaEntity
import com.lanphotonas.app.network.BackendApi
import com.lanphotonas.app.network.ServerLicenseStatus
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class UploadTaskStatus {
    PENDING,
    UPLOADING,
    MERGING,
    FAILED,
    COMPLETED,
    PAUSED,
}

@Immutable
data class UploadTaskUi(
    val taskId: String,
    val fileHash: String,
    val fileName: String,
    val mediaUri: String,
    val mimeType: String?,
    val takenAtMillis: Long?,
    val totalBytes: Long,
    val uploadedBytes: Long,
    val uploadedChunks: Int,
    val totalChunks: Int,
    val progressPercent: Int,
    val status: UploadTaskStatus,
    val errorMessage: String?,
) {
    val remainingBytes: Long
        get() = (totalBytes - uploadedBytes).coerceAtLeast(0L)
}

@Immutable
data class UploadManagerSnapshot(
    val tasks: List<UploadTaskUi> = emptyList(),
    val totalTasks: Int = 0,
    val completedTasks: Int = 0,
    val runningTasks: Int = 0,
    val pendingTasks: Int = 0,
    val failedTasks: Int = 0,
    val uploadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val remainingBytes: Long = 0L,
    val speedBytesPerSecond: Double = 0.0,
    val etaSeconds: Long? = null,
    val isUploadingRunning: Boolean = false,
    val isPaused: Boolean = false,
    val allComplete: Boolean = false,
    val licensePromptMessage: String? = null,
)

enum class UploadManagerActionOutcome {
    STARTED,
    IGNORED_ACTIVE,
    NOTHING_TO_DO,
    TRIAL_LIMIT_REACHED,
    PREFLIGHT_FAILED,
}

data class UploadManagerActionResult(
    val outcome: UploadManagerActionOutcome,
    val enqueuedCount: Int = 0,
    val deferredCount: Int = 0,
    val errorMessage: String? = null,
)

@OptIn(FlowPreview::class)
class UploadManager(
    context: Context,
    private val workManager: WorkManager,
    private val dao: LocalMediaDao,
    private val ignoredDao: IgnoredMediaDao,
    private val scheduler: UploadScheduler,
    private val api: BackendApi,
) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val rebuildMutex = Mutex()
    private val engineRunning = AtomicBoolean(false)
    private val pausedByUser = AtomicBoolean(false)
    private val speedSamples = ArrayDeque<SpeedSample>()
    private val manualPendingHashes = mutableSetOf<String>()
    private val ignoredUris = mutableSetOf<String>()
    private var metadataByHash: Map<String, LocalMediaEntity> = emptyMap()
    private var latestWorkInfos: List<WorkInfo> = emptyList()
    private var licenseBlockedMessage: String? = null
    private var licensePromptDismissed = false

    private val currentRoundTag = MutableStateFlow(
        preferences.getString(KEY_ROUND_ID, null)
            ?.let { "${UploadScheduler.TAG_UPLOAD_ROUND}$it" },
    )
    private val _snapshot = MutableStateFlow(UploadManagerSnapshot())
    val snapshot: StateFlow<UploadManagerSnapshot> = _snapshot.asStateFlow()

    init {
        scope.launch {
            currentRoundTag
                .filterNotNull()
                .flatMapLatest { tag ->
                    workManager.getWorkInfosByTagFlow(tag)
                }
                .sample(300)
                .collect { workInfos ->
                    latestWorkInfos = workInfos
                    val licenseMessage = workInfos.firstNotNullOfOrNull {
                        it.licenseRequiredMessage()
                    }
                    if (
                        licenseMessage != null &&
                        !licensePromptDismissed &&
                        licenseBlockedMessage != licenseMessage
                    ) {
                        licenseBlockedMessage = licenseMessage
                        pausedByUser.set(true)
                        engineRunning.set(false)
                        currentRoundTag.value?.let {
                            workManager.cancelAllWorkByTag(it)
                        }
                    }
                    refreshMetadata()
                    rebuild()
                }
        }
        scope.launch {
            while (isActive) {
                delay(1_000)
                rebuild()
            }
        }
        if (currentRoundTag.value != null) {
            scope.launch {
                if (!preferences.getBoolean(KEY_ROUND_CONTROLLED, false)) {
                    // A round created by an older build was not quota-limited.
                    // Discard it before WorkManager can resume the old batch.
                    workManager.cancelAllWorkByTag(requireNotNull(currentRoundTag.value))
                    preferences.edit()
                        .remove(KEY_ROUND_ID)
                        .remove(KEY_ROUND_CONTROLLED)
                        .apply()
                    currentRoundTag.value = null
                    latestWorkInfos = emptyList()
                    _snapshot.value = UploadManagerSnapshot()
                } else {
                    ignoredUris += ignoredDao.getIgnoredUris()
                    refreshMetadata()
                    rebuild()
                }
            }
        }
    }

    suspend fun startNewBackupRound(
        baseUrl: String,
    ): UploadManagerActionResult = withContext(Dispatchers.IO) {
        if (!engineRunning.compareAndSet(false, true)) {
            return@withContext UploadManagerActionResult(
                UploadManagerActionOutcome.IGNORED_ACTIVE,
            )
        }
        pausedByUser.set(false)
        licensePromptDismissed = false
        licenseBlockedMessage = null
        manualPendingHashes.clear()

        val pendingBeforeCheck = dao.getPendingUploads()
            .filter { !it.fileHash.isNullOrBlank() }
        if (pendingBeforeCheck.isEmpty()) {
            engineRunning.set(false)
            _snapshot.value = UploadManagerSnapshot()
            return@withContext UploadManagerActionResult(
                UploadManagerActionOutcome.NOTHING_TO_DO,
            )
        }

        val licenseStatus: ServerLicenseStatus
        val completedHashes: Set<String>
        try {
            licenseStatus = api.getLicenseStatus(baseUrl)
            completedHashes = api.checkHashes(
                baseUrl,
                pendingBeforeCheck.mapNotNull { it.fileHash },
            )
        } catch (cancelled: CancellationException) {
            engineRunning.set(false)
            throw cancelled
        } catch (error: Exception) {
            engineRunning.set(false)
            return@withContext UploadManagerActionResult(
                outcome = UploadManagerActionOutcome.PREFLIGHT_FAILED,
                errorMessage = error.message,
            )
        }

        val checkedAt = System.currentTimeMillis()
        dao.applyBackendHashCheck(
            indexedMedia = pendingBeforeCheck,
            confirmedHashes = completedHashes,
            checkedAtMillis = checkedAt,
        )
        val pending = pendingBeforeCheck
            .filter { it.fileHash !in completedHashes }
            .distinctBy { it.fileHash }
        if (pending.isEmpty()) {
            engineRunning.set(false)
            _snapshot.value = UploadManagerSnapshot()
            return@withContext UploadManagerActionResult(
                outcome = UploadManagerActionOutcome.NOTHING_TO_DO,
            )
        }

        val allowed = if (licenseStatus.isPro) {
            pending
        } else {
            pending.take(licenseStatus.remainingTrialSlots)
        }
        val deferredCount = pending.size - allowed.size
        if (allowed.isEmpty()) {
            engineRunning.set(false)
            licenseBlockedMessage = ChunkedUploadWorker.LICENSE_REQUIRED_MESSAGE
            rebuild()
            return@withContext UploadManagerActionResult(
                outcome = UploadManagerActionOutcome.TRIAL_LIMIT_REACHED,
                deferredCount = deferredCount,
            )
        }

        metadataByHash = allowed.associateBy { requireNotNull(it.fileHash) }
        manualPendingHashes += allowed.mapNotNull { it.fileHash }
        val roundId = "r-${UUID.randomUUID()}"
        preferences.edit()
            .putString(KEY_ROUND_ID, roundId)
            .putBoolean(KEY_ROUND_CONTROLLED, true)
            .apply()
        speedSamples.clear()
        latestWorkInfos = emptyList()
        currentRoundTag.value = "${UploadScheduler.TAG_UPLOAD_ROUND}$roundId"

        allowed.forEach { media ->
            enqueueMedia(media, baseUrl, roundId, replaceExisting = true)
        }
        workManager.pruneWork()
        rebuild()
        UploadManagerActionResult(
            outcome = UploadManagerActionOutcome.STARTED,
            enqueuedCount = allowed.size,
            deferredCount = deferredCount,
        )
    }

    suspend fun pauseAll() = withContext(Dispatchers.IO) {
        val roundTag = currentRoundTag.value ?: return@withContext
        pausedByUser.set(true)
        engineRunning.set(false)
        workManager.cancelAllWorkByTag(roundTag)
        rebuild()
    }

    /**
     * Cancels both in-memory and WorkManager state before changing accounts.
     * Hashes remain cached, while account-specific "backed up" marks are reset.
     */
    suspend fun resetForAccountSwitch() = withContext(Dispatchers.IO) {
        pausedByUser.set(true)
        engineRunning.set(false)
        manualPendingHashes.clear()
        metadataByHash = emptyMap()
        latestWorkInfos = emptyList()
        ignoredUris.clear()
        speedSamples.clear()
        licenseBlockedMessage = null
        licensePromptDismissed = false
        preferences.edit()
            .remove(KEY_ROUND_ID)
            .remove(KEY_ROUND_CONTROLLED)
            .apply()
        currentRoundTag.value = null
        workManager.cancelAllWorkByTag(UploadScheduler.TAG_UPLOAD)
        dao.resetAccountBackupState()
        _snapshot.value = UploadManagerSnapshot()
    }

    suspend fun retryAll(
        baseUrl: String,
    ): UploadManagerActionResult = withContext(Dispatchers.IO) {
        if (!engineRunning.compareAndSet(false, true)) {
            return@withContext UploadManagerActionResult(
                UploadManagerActionOutcome.IGNORED_ACTIVE,
            )
        }
        pausedByUser.set(false)
        licensePromptDismissed = false
        licenseBlockedMessage = null
        if (!preferences.getBoolean(KEY_ROUND_CONTROLLED, false)) {
            currentRoundTag.value?.let {
                workManager.cancelAllWorkByTag(it)
            }
            preferences.edit()
                .remove(KEY_ROUND_ID)
                .remove(KEY_ROUND_CONTROLLED)
                .apply()
            currentRoundTag.value = null
            latestWorkInfos = emptyList()
            engineRunning.set(false)
            return@withContext startNewBackupRound(baseUrl)
        }
        val roundId = preferences.getString(KEY_ROUND_ID, null)
            ?: run {
                engineRunning.set(false)
                return@withContext startNewBackupRound(baseUrl)
            }
        val candidates = _snapshot.value.tasks.filter {
            it.status != UploadTaskStatus.COMPLETED
        }
        if (candidates.isEmpty()) {
            engineRunning.set(false)
            rebuild()
            return@withContext UploadManagerActionResult(
                UploadManagerActionOutcome.NOTHING_TO_DO,
            )
        }
        refreshMetadata()
        candidates.forEach { task ->
            val media = metadataByHash[task.fileHash] ?: return@forEach
            manualPendingHashes += task.fileHash
            enqueueMedia(
                media = media,
                baseUrl = baseUrl,
                roundId = roundId,
                replaceExisting = true,
            )
        }
        rebuild()
        UploadManagerActionResult(
            outcome = UploadManagerActionOutcome.STARTED,
            enqueuedCount = candidates.size,
        )
    }

    suspend fun retryTask(
        task: UploadTaskUi,
        baseUrl: String,
    ): UploadManagerActionResult = withContext(Dispatchers.IO) {
        if (!engineRunning.compareAndSet(false, true)) {
            return@withContext UploadManagerActionResult(
                UploadManagerActionOutcome.IGNORED_ACTIVE,
            )
        }
        pausedByUser.set(false)
        licensePromptDismissed = false
        licenseBlockedMessage = null
        if (!preferences.getBoolean(KEY_ROUND_CONTROLLED, false)) {
            currentRoundTag.value?.let {
                workManager.cancelAllWorkByTag(it)
            }
            preferences.edit()
                .remove(KEY_ROUND_ID)
                .remove(KEY_ROUND_CONTROLLED)
                .apply()
            currentRoundTag.value = null
            latestWorkInfos = emptyList()
            engineRunning.set(false)
            return@withContext startNewBackupRound(baseUrl)
        }
        val roundId = preferences.getString(KEY_ROUND_ID, null)
            ?: run {
                engineRunning.set(false)
                return@withContext UploadManagerActionResult(
                    UploadManagerActionOutcome.NOTHING_TO_DO,
                )
            }
        refreshMetadata()
        val media = metadataByHash[task.fileHash]
        if (media == null || task.status == UploadTaskStatus.COMPLETED) {
            engineRunning.set(false)
            return@withContext UploadManagerActionResult(
                UploadManagerActionOutcome.NOTHING_TO_DO,
            )
        }
        manualPendingHashes += task.fileHash
        enqueueMedia(media, baseUrl, roundId, replaceExisting = true)
        rebuild()
        UploadManagerActionResult(
            outcome = UploadManagerActionOutcome.STARTED,
            enqueuedCount = 1,
        )
    }

    suspend fun skipTask(task: UploadTaskUi) = withContext(Dispatchers.IO) {
        ignoredDao.ignore(
            IgnoredMediaEntity(
                mediaUri = task.mediaUri,
                fileName = task.fileName,
                ignoredAt = System.currentTimeMillis(),
            ),
        )
        ignoredUris += task.mediaUri
        workManager.cancelWorkById(UUID.fromString(task.taskId))
        dao.deleteIndexedRecords(listOf(task.mediaUri))
        metadataByHash = metadataByHash - task.fileHash
        manualPendingHashes.remove(task.fileHash)
        rebuild()
    }

    suspend fun removeDeletedTask(task: UploadTaskUi) = withContext(Dispatchers.IO) {
        workManager.cancelWorkById(UUID.fromString(task.taskId))
        dao.deleteIndexedRecords(listOf(task.mediaUri))
        metadataByHash = metadataByHash - task.fileHash
        manualPendingHashes.remove(task.fileHash)
        rebuild()
    }

    suspend fun acknowledgeLicensePrompt() = withContext(Dispatchers.IO) {
        licensePromptDismissed = true
        licenseBlockedMessage = null
        rebuild()
    }

    private fun enqueueMedia(
        media: LocalMediaEntity,
        baseUrl: String,
        roundId: String,
        replaceExisting: Boolean,
    ) {
        scheduler.enqueue(
            source = UploadSource(
                contentUri = media.uri,
                fileName = media.fileName,
                totalSize = media.fileSize,
                mimeType = media.mimeType,
                fileHash = requireNotNull(media.fileHash),
                takenAtMillis = media.dateTakenMillis
                    ?: media.dateModifiedMillis
                    ?: System.currentTimeMillis(),
            ),
            baseUrl = baseUrl,
            replaceExisting = replaceExisting,
            roundId = roundId,
        )
    }

    private suspend fun refreshMetadata() {
        val hashes = latestWorkInfos
            .mapNotNull(::workHash)
            .toSet()
        if (hashes.isNotEmpty() && hashes.all(metadataByHash::containsKey)) return
        metadataByHash = dao.getAllIndexedMedia()
            .mapNotNull { media -> media.fileHash?.let { it to media } }
            .toMap()
    }

    private suspend fun rebuild() = rebuildMutex.withLock {
        val selectedByHash = latestWorkInfos
            .groupBy(::workHash)
            .filterKeys { it != null }
            .mapValues { (_, chain) -> selectCurrentWork(chain) }
        val now = System.currentTimeMillis()

        val tasks = selectedByHash.values.mapNotNull { info ->
            val hash = workHash(info) ?: return@mapNotNull null
            val media = metadataByHash[hash] ?: return@mapNotNull null
            if (media.uri in ignoredUris) return@mapNotNull null
            val totalBytes = info.progress.getLong(
                ChunkedUploadWorker.KEY_TOTAL_BYTES,
                media.fileSize,
            )
            val rawUploadedBytes = info.progress.getLong(
                ChunkedUploadWorker.KEY_UPLOADED_BYTES,
                0L,
            )
            val uploadedBytes = if (info.state == WorkInfo.State.SUCCEEDED) {
                totalBytes
            } else {
                rawUploadedBytes.coerceIn(0L, totalBytes.coerceAtLeast(0L))
            }
            val phase = info.progress.getString(ChunkedUploadWorker.KEY_PHASE)
            var status = when (info.state) {
                WorkInfo.State.RUNNING ->
                    if (phase == "MERGING") UploadTaskStatus.MERGING
                    else UploadTaskStatus.UPLOADING
                WorkInfo.State.ENQUEUED,
                WorkInfo.State.BLOCKED -> UploadTaskStatus.PENDING
                WorkInfo.State.SUCCEEDED -> UploadTaskStatus.COMPLETED
                WorkInfo.State.FAILED -> UploadTaskStatus.FAILED
                WorkInfo.State.CANCELLED -> UploadTaskStatus.PAUSED
            }
            if (
                hash in manualPendingHashes &&
                status in setOf(
                    UploadTaskStatus.FAILED,
                    UploadTaskStatus.PAUSED,
                    UploadTaskStatus.PENDING,
                )
            ) {
                status = UploadTaskStatus.PENDING
            }
            if (
                hash in manualPendingHashes &&
                info.state in setOf(
                    WorkInfo.State.RUNNING,
                    WorkInfo.State.SUCCEEDED,
                )
            ) {
                manualPendingHashes.remove(hash)
            }
            val percent = when {
                status == UploadTaskStatus.COMPLETED -> 100
                totalBytes > 0L ->
                    ((uploadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                else -> info.progress.getInt(
                    ChunkedUploadWorker.KEY_PROGRESS_PERCENT,
                    0,
                )
            }
            UploadTaskUi(
                taskId = info.id.toString(),
                fileHash = hash,
                fileName = media.fileName,
                mediaUri = media.uri,
                mimeType = media.mimeType,
                takenAtMillis = media.dateTakenMillis,
                totalBytes = totalBytes,
                uploadedBytes = uploadedBytes,
                uploadedChunks = info.progress.getInt(
                    ChunkedUploadWorker.KEY_UPLOADED_CHUNKS,
                    0,
                ),
                totalChunks = info.progress.getInt(
                    ChunkedUploadWorker.KEY_TOTAL_CHUNKS,
                    0,
                ),
                progressPercent = percent,
                status = status,
                errorMessage = info.outputData.getString(
                    ChunkedUploadWorker.KEY_ERROR,
                ),
            )
        }.sortedWith(
            compareBy<UploadTaskUi> { statusPriority(it.status) }
                .thenByDescending { it.progressPercent }
                .thenBy { it.fileName },
        )

        val running = tasks.count {
            it.status == UploadTaskStatus.UPLOADING ||
                it.status == UploadTaskStatus.MERGING
        }
        val completed = tasks.count { it.status == UploadTaskStatus.COMPLETED }
        val failed = tasks.count {
            it.status == UploadTaskStatus.FAILED ||
                it.status == UploadTaskStatus.PAUSED
        }
        val pending = tasks.count { it.status == UploadTaskStatus.PENDING }
        val totalBytes = tasks.sumOf { it.totalBytes }
        val uploadedBytes = tasks.sumOf { it.uploadedBytes }
        val remainingBytes = tasks.sumOf { it.remainingBytes }
        val hasWorkActive = tasks.any {
            it.status in setOf(
                UploadTaskStatus.UPLOADING,
                UploadTaskStatus.MERGING,
            )
        }
        if (tasks.isNotEmpty()) {
            engineRunning.set(hasWorkActive && !pausedByUser.get())
        }

        val active = engineRunning.get() && !pausedByUser.get()
        if (active) {
            recordSpeedSample(now, uploadedBytes)
        } else {
            speedSamples.clear()
        }
        val speed = currentWindowSpeed(now)?.takeIf { active } ?: 0.0
        val etaSeconds = if (active && speed > 0.0 && remainingBytes > 0L) {
            kotlin.math.ceil(remainingBytes / speed).toLong()
        } else {
            null
        }
        val allComplete = tasks.isNotEmpty() && completed == tasks.size
        _snapshot.value = UploadManagerSnapshot(
            tasks = tasks,
            totalTasks = tasks.size,
            completedTasks = completed,
            runningTasks = running,
            pendingTasks = pending,
            failedTasks = failed,
            uploadedBytes = uploadedBytes,
            totalBytes = totalBytes,
            remainingBytes = remainingBytes,
            speedBytesPerSecond = speed,
            etaSeconds = etaSeconds,
            isUploadingRunning = active && !allComplete,
            isPaused = pausedByUser.get() && !allComplete,
            allComplete = allComplete,
            licensePromptMessage = licenseBlockedMessage,
        )
    }

    private fun recordSpeedSample(timestamp: Long, uploadedBytes: Long) {
        if (speedSamples.peekLast()?.bytes == uploadedBytes) return
        speedSamples.addLast(SpeedSample(timestamp, uploadedBytes))
        val cutoff = timestamp - SPEED_WINDOW_MS
        while (speedSamples.size > 2 && speedSamples.first.timestamp < cutoff) {
            speedSamples.removeFirst()
        }
    }

    private fun currentWindowSpeed(timestamp: Long): Double? {
        val cutoff = timestamp - SPEED_WINDOW_MS
        while (speedSamples.size > 1 && speedSamples.first.timestamp < cutoff) {
            speedSamples.removeFirst()
        }
        if (speedSamples.size < 2) return null
        val first = speedSamples.first
        val last = speedSamples.last
        val elapsedMs = last.timestamp - first.timestamp
        if (elapsedMs <= 0L || last.bytes < first.bytes) return null
        return (last.bytes - first.bytes) * 1_000.0 / elapsedMs
    }

    private fun selectCurrentWork(chain: List<WorkInfo>): WorkInfo =
        chain.firstOrNull { it.state == WorkInfo.State.RUNNING }
            ?: chain.firstOrNull { it.state == WorkInfo.State.ENQUEUED }
            ?: chain.firstOrNull { it.state == WorkInfo.State.BLOCKED }
            ?: chain.last()

    private fun workHash(info: WorkInfo): String? =
        info.tags.firstOrNull { it.startsWith(HASH_TAG_PREFIX) }
            ?.removePrefix(HASH_TAG_PREFIX)

    private fun WorkInfo.licenseRequiredMessage(): String? {
        if (!outputData.getBoolean(ChunkedUploadWorker.KEY_LICENSE_REQUIRED, false)) {
            return null
        }
        return outputData.getString(ChunkedUploadWorker.KEY_ERROR)
            ?: ChunkedUploadWorker.LICENSE_REQUIRED_MESSAGE
    }

    private fun statusPriority(status: UploadTaskStatus): Int = when (status) {
        UploadTaskStatus.UPLOADING,
        UploadTaskStatus.MERGING -> 0
        UploadTaskStatus.FAILED,
        UploadTaskStatus.PENDING,
        UploadTaskStatus.PAUSED -> 1
        UploadTaskStatus.COMPLETED -> 2
    }

    private data class SpeedSample(
        val timestamp: Long,
        val bytes: Long,
    )

    companion object {
        private const val PREFS_NAME = "lanphoto_upload_manager"
        private const val KEY_ROUND_ID = "current_round_id"
        private const val KEY_ROUND_CONTROLLED = "current_round_controlled"
        private const val SPEED_WINDOW_MS = 5_000L
        private const val HASH_TAG_PREFIX = "upload_hash_"
    }
}

