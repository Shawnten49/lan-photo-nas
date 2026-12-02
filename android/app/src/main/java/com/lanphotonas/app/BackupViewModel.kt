package com.lanphotonas.app

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lanphotonas.app.data.BackedUpMediaEntity
import com.lanphotonas.app.network.ServerLicenseStatus
import com.lanphotonas.app.i18n.RuntimeI18n
import com.lanphotonas.app.upload.UploadManagerActionOutcome
import com.lanphotonas.app.upload.UploadManagerActionResult
import com.lanphotonas.app.upload.UploadTaskStatus
import com.lanphotonas.app.upload.UploadTaskUi
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Immutable
data class UploadTaskProgress(
    val progressPercent: Int,
    val uploadedBytes: Long,
    val uploadedChunks: Int,
    val errorMessage: String?,
)

@Immutable
data class BackupUiState(
    val tasks: List<UploadTaskUi> = emptyList(),
    val progressByTaskId: Map<String, UploadTaskProgress> = emptyMap(),
    val totalCount: Int = 0,
    val completedCount: Int = 0,
    val runningCount: Int = 0,
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val uploadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val remainingBytes: Long = 0L,
    val speedBytesPerSecond: Double = 0.0,
    val etaSeconds: Long? = null,
    val isUploadingRunning: Boolean = false,
    val isPaused: Boolean = false,
    val allComplete: Boolean = false,
    val availablePendingCount: Int = 0,
    val releaseBytes: Long = 0L,
    val releaseCount: Int = 0,
    val licenseStatus: ServerLicenseStatus = ServerLicenseStatus(),
    val licenseLoading: Boolean = false,
    val licenseError: String = "",
    val licensePromptMessage: String? = null,
    val deleteIntentSender: IntentSender? = null,
    val message: String = "",
    val error: String = "",
) {
    val overallProgress: Float
        get() = if (totalCount <= 0) 0f else {
            (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        }

    val activeTasks: List<UploadTaskUi>
        get() = tasks.filter {
            it.status == UploadTaskStatus.UPLOADING ||
                it.status == UploadTaskStatus.MERGING
        }

    val waitingTasks: List<UploadTaskUi>
        get() = tasks.filter {
            it.status == UploadTaskStatus.PENDING ||
                it.status == UploadTaskStatus.FAILED ||
                it.status == UploadTaskStatus.PAUSED
        }

    val completedTasks: List<UploadTaskUi>
        get() = tasks.filter { it.status == UploadTaskStatus.COMPLETED }
}

class BackupViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as LanPhotoApplication).container
    private val uploadManager = container.uploadManager
    private val licenseManager = container.serverLicenseManager
    private val dao = container.database.localMediaDao()
    private val resolver = application.contentResolver
    private var pendingReleaseUris: List<String> = emptyList()
    private var lastObservedCompleted = -1
    private var counterRefreshJob: Job? = null
    private var licenseRefreshJob: Job? = null
    private var lastStructureSignature: List<Any> = emptyList()
    private var pendingTaskDeletion: UploadTaskUi? = null
    private var activeBaseUrl: String = ""
    private var lastLicensePromptMessage: String? = null
    private val localCountersMutex = Mutex()
    private var localCountersCachedAt = 0L
    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            uploadManager.snapshot.collect { snapshot ->
                val prepared = withContext(Dispatchers.Default) {
                    val structure = snapshot.tasks.map { task ->
                        task.copy(
                            uploadedBytes = 0L,
                            uploadedChunks = 0,
                            progressPercent = 0,
                            errorMessage = if (
                                task.status == UploadTaskStatus.FAILED
                            ) {
                                task.errorMessage
                            } else {
                                null
                            },
                        )
                    }
                    val signature = structure.map {
                        listOf(
                            it.taskId,
                            it.fileHash,
                            it.status,
                            it.fileName,
                            it.totalBytes,
                            it.totalChunks,
                            it.errorMessage,
                        )
                    }
                    val progress = snapshot.tasks.associate { task ->
                        task.taskId to UploadTaskProgress(
                            progressPercent = task.progressPercent,
                            uploadedBytes = task.uploadedBytes,
                            uploadedChunks = task.uploadedChunks,
                            errorMessage = task.errorMessage,
                        )
                    }
                    PreparedBackupUpdate(
                        structure = structure,
                        signature = signature,
                        progress = progress,
                    )
                }
                val structureChanged = prepared.signature != lastStructureSignature
                if (structureChanged) lastStructureSignature = prepared.signature
                _uiState.update {
                    it.copy(
                        tasks = if (structureChanged) {
                            prepared.structure
                        } else {
                            it.tasks
                        },
                        progressByTaskId = prepared.progress,
                        totalCount = snapshot.totalTasks,
                        completedCount = snapshot.completedTasks,
                        runningCount = snapshot.runningTasks,
                        pendingCount = snapshot.pendingTasks,
                        failedCount = snapshot.failedTasks,
                        uploadedBytes = snapshot.uploadedBytes,
                        totalBytes = snapshot.totalBytes,
                        remainingBytes = snapshot.remainingBytes,
                        speedBytesPerSecond = snapshot.speedBytesPerSecond,
                        etaSeconds = snapshot.etaSeconds,
                        isUploadingRunning = snapshot.isUploadingRunning,
                        isPaused = snapshot.isPaused,
                        allComplete = snapshot.allComplete,
                        licensePromptMessage = snapshot.licensePromptMessage,
                    )
                }
                syncLicenseRefreshLoop(snapshot.isUploadingRunning)
                val promptMessage = snapshot.licensePromptMessage
                if (
                    promptMessage != null &&
                    promptMessage != lastLicensePromptMessage &&
                    activeBaseUrl.isNotBlank()
                ) {
                    viewModelScope.launch {
                        licenseManager.refresh(activeBaseUrl)
                    }
                }
                lastLicensePromptMessage = promptMessage
                if (snapshot.completedTasks != lastObservedCompleted) {
                    lastObservedCompleted = snapshot.completedTasks
                    scheduleLocalCounterRefresh()
                }
            }
        }
        viewModelScope.launch {
            refreshLocalCounters(force = true)
        }
        viewModelScope.launch {
            licenseManager.state.collect { licenseState ->
                _uiState.update {
                    it.copy(
                        licenseStatus = licenseState.status,
                        licenseLoading = licenseState.loading,
                        licenseError = licenseState.error,
                    )
                }
            }
        }
    }

    fun startOrPause(baseUrl: String) {
        if (baseUrl.isNotBlank()) activeBaseUrl = baseUrl
        if (_uiState.value.isUploadingRunning) {
            viewModelScope.launch {
                uploadManager.pauseAll()
                _uiState.update { it.copy(message = RuntimeI18n.get("backup.pauseMessage")) }
            }
            return
        }
        if (baseUrl.isBlank()) {
            _uiState.update { it.copy(error = RuntimeI18n.get("server.selectFirst")) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(error = "", message = "") }
            val result = if (
                _uiState.value.tasks.isEmpty() || _uiState.value.allComplete
            ) {
                uploadManager.startNewBackupRound(baseUrl)
            } else {
                uploadManager.retryAll(baseUrl)
            }
            handleResult(result)
            if (baseUrl.isNotBlank()) licenseManager.refresh(baseUrl)
            refreshLocalCounters(force = true)
        }
    }

    fun retryAll(baseUrl: String) {
        if (baseUrl.isNotBlank()) activeBaseUrl = baseUrl
        if (_uiState.value.isUploadingRunning) return
        if (baseUrl.isBlank()) {
            _uiState.update { it.copy(error = RuntimeI18n.get("server.selectFirst")) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(error = "", message = "") }
            handleResult(uploadManager.retryAll(baseUrl))
            if (baseUrl.isNotBlank()) licenseManager.refresh(baseUrl)
        }
    }

    fun retryTask(task: UploadTaskUi, baseUrl: String) {
        if (baseUrl.isNotBlank()) activeBaseUrl = baseUrl
        if (_uiState.value.isUploadingRunning) return
        if (baseUrl.isBlank()) {
            _uiState.update { it.copy(error = RuntimeI18n.get("server.selectFirst")) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(error = "", message = "") }
            handleResult(uploadManager.retryTask(task, baseUrl))
            if (baseUrl.isNotBlank()) licenseManager.refresh(baseUrl)
        }
    }

    fun skipTask(task: UploadTaskUi) {
        viewModelScope.launch {
            uploadManager.skipTask(task)
            _uiState.update {
                it.copy(
                    message = RuntimeI18n.format(
                        "backup.skipMessage",
                        "name" to task.fileName,
                    ),
                )
            }
            refreshLocalCounters(force = true)
        }
    }

    fun requestDeleteTask(task: UploadTaskUi) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) {
            _uiState.update {
                it.copy(error = RuntimeI18n.get("backup.android11Delete"))
            }
            return
        }
        viewModelScope.launch {
            val intentSender = runCatching {
                MediaStore.createDeleteRequest(
                    resolver,
                    listOf(Uri.parse(task.mediaUri)),
                ).intentSender
            }.getOrElse { error ->
                _uiState.update {
                    it.copy(error = error.message ?: RuntimeI18n.get("backup.deleteRequestFailed"))
                }
                return@launch
            }
            pendingTaskDeletion = task
            pendingReleaseUris = emptyList()
            _uiState.update { it.copy(deleteIntentSender = intentSender) }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = "", error = "") }
    }

    fun resetForAccountSwitch() {
        counterRefreshJob?.cancel()
        licenseRefreshJob?.cancel()
        licenseRefreshJob = null
        pendingReleaseUris = emptyList()
        pendingTaskDeletion = null
        activeBaseUrl = ""
        lastLicensePromptMessage = null
        lastObservedCompleted = -1
        lastStructureSignature = emptyList()
        localCountersCachedAt = 0L
        licenseManager.reset()
        _uiState.value = BackupUiState()
    }

    fun refreshPendingCounts(baseUrl: String = "") {
        if (baseUrl.isNotBlank()) activeBaseUrl = baseUrl
        viewModelScope.launch {
            refreshLocalCounters()
            if (activeBaseUrl.isNotBlank()) {
                licenseManager.refresh(activeBaseUrl)
            }
        }
    }

    fun dismissLicensePrompt() {
        viewModelScope.launch {
            uploadManager.acknowledgeLicensePrompt()
            lastLicensePromptMessage = null
            _uiState.update { it.copy(licensePromptMessage = null) }
        }
    }

    fun requestReleaseSpace() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) {
            _uiState.update {
                it.copy(error = RuntimeI18n.get("backup.android11BulkDelete"))
            }
            return
        }
        viewModelScope.launch {
            val candidates = withContext(Dispatchers.IO) {
                currentReleaseCandidates()
            }
            if (candidates.isEmpty()) {
                _uiState.update { it.copy(error = RuntimeI18n.get("backup.noReleaseMedia")) }
                return@launch
            }
            val uris = candidates.map { Uri.parse(it.uri) }
            val intentSender = runCatching {
                MediaStore.createDeleteRequest(resolver, uris).intentSender
            }.getOrElse { error ->
                _uiState.update {
                    it.copy(error = error.message ?: RuntimeI18n.get("backup.deleteRequestBulkFailed"))
                }
                return@launch
            }
            pendingTaskDeletion = null
            pendingReleaseUris = uris.map(Uri::toString)
            _uiState.update { it.copy(deleteIntentSender = intentSender) }
        }
    }

    fun consumeDeleteIntent() {
        _uiState.update { it.copy(deleteIntentSender = null) }
    }

    fun onDeleteResult(success: Boolean) {
        viewModelScope.launch {
            if (success) {
                val deletedTask = pendingTaskDeletion
                if (deletedTask != null) {
                    uploadManager.removeDeletedTask(deletedTask)
                    _uiState.update {
                        it.copy(
                            message = RuntimeI18n.format(
                                "backup.deletedMessage",
                                "name" to deletedTask.fileName,
                            ),
                        )
                    }
                    pendingTaskDeletion = null
                    refreshLocalCounters(force = true)
                    return@launch
                }
                val uris = pendingReleaseUris.ifEmpty {
                    withContext(Dispatchers.IO) {
                        dao.getAllBackedUp()
                            .filterNot { uriExists(it.uri) }
                            .map { it.uri }
                    }
                }
                if (uris.isNotEmpty()) {
                    dao.deleteBackedUpRecords(uris)
                    dao.deleteIndexedRecords(uris)
                }
                _uiState.update {
                    it.copy(
                        message = RuntimeI18n.format(
                            "backup.releasedMessage",
                            "size" to formatByteCount(_uiState.value.releaseBytes),
                        ),
                    )
                }
            } else {
                _uiState.update { it.copy(message = RuntimeI18n.get("backup.releaseCancelled")) }
            }
            pendingTaskDeletion = null
            pendingReleaseUris = emptyList()
            refreshLocalCounters(force = true)
        }
    }

    private fun handleResult(result: UploadManagerActionResult) {
        when (result.outcome) {
            UploadManagerActionOutcome.STARTED ->
                _uiState.update {
                    it.copy(
                        message = if (result.deferredCount > 0) {
                            RuntimeI18n.format(
                                "backup.trialLimitedStart",
                                "enqueued" to result.enqueuedCount,
                                "deferred" to result.deferredCount,
                            )
                        } else {
                            RuntimeI18n.get("backup.started")
                        },
                    )
                }
            UploadManagerActionOutcome.NOTHING_TO_DO ->
                _uiState.update {
                    it.copy(
                        message = if (it.allComplete) {
                            RuntimeI18n.get("backup.roundComplete")
                        } else {
                            RuntimeI18n.get("backup.noUploads")
                        },
                    )
                }
            UploadManagerActionOutcome.TRIAL_LIMIT_REACHED ->
                _uiState.update {
                    it.copy(
                        message = "",
                        error = "",
                        licensePromptMessage = RuntimeI18n.get("license.trialPrompt"),
                    )
                }
            UploadManagerActionOutcome.PREFLIGHT_FAILED ->
                _uiState.update {
                    it.copy(
                        error = RuntimeI18n.format(
                            "backup.preflightFailed",
                            "error" to result.errorMessage.orEmpty(),
                        ),
                    )
                }
            UploadManagerActionOutcome.IGNORED_ACTIVE -> Unit
        }
    }

    private fun syncLicenseRefreshLoop(isUploading: Boolean) {
        if (!isUploading) {
            licenseRefreshJob?.cancel()
            licenseRefreshJob = null
            return
        }
        if (licenseRefreshJob?.isActive == true) return
        licenseRefreshJob = viewModelScope.launch {
            while (isActive) {
                val baseUrl = activeBaseUrl
                if (
                    baseUrl.isBlank() ||
                    !_uiState.value.isUploadingRunning
                ) {
                    break
                }
                licenseManager.refresh(
                    baseUrl = baseUrl,
                    showLoading = false,
                )
                delay(LICENSE_REFRESH_INTERVAL_MS)
            }
        }
    }

    private suspend fun refreshLocalCounters(force: Boolean = false) {
        localCountersMutex.withLock {
            val now = System.currentTimeMillis()
            if (
                !force &&
                localCountersCachedAt > 0L &&
                now - localCountersCachedAt < LOCAL_COUNTER_CACHE_TTL_MS
            ) {
                return
            }
            val counters = withContext(Dispatchers.IO) {
                val pendingCount = dao.getPendingUploads().size
                val releaseCandidates = currentReleaseCandidates()
                CounterSnapshot(
                    pendingCount = pendingCount,
                    releaseBytes = releaseCandidates.sumOf(
                        BackedUpMediaEntity::fileSize,
                    ),
                    releaseCount = releaseCandidates.size,
                )
            }
            localCountersCachedAt = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    availablePendingCount = counters.pendingCount,
                    releaseBytes = counters.releaseBytes,
                    releaseCount = counters.releaseCount,
                )
            }
        }
    }

    private fun scheduleLocalCounterRefresh() {
        counterRefreshJob?.cancel()
        counterRefreshJob = viewModelScope.launch {
            delay(500)
            refreshLocalCounters(force = true)
        }
    }

    private suspend fun currentReleaseCandidates(): List<BackedUpMediaEntity> =
        dao.getAllBackedUp().filter { uriExists(it.uri) }

    private fun uriExists(uri: String): Boolean = runCatching {
        resolver.query(
            Uri.parse(uri),
            arrayOf(MediaStore.MediaColumns._ID),
            null,
            null,
            null,
        )?.use { it.moveToFirst() } == true
    }.getOrDefault(false)

    private data class PreparedBackupUpdate(
        val structure: List<UploadTaskUi>,
        val signature: List<Any>,
        val progress: Map<String, UploadTaskProgress>,
    )

    private data class CounterSnapshot(
        val pendingCount: Int,
        val releaseBytes: Long,
        val releaseCount: Int,
    )

    companion object {
        private const val LOCAL_COUNTER_CACHE_TTL_MS = 30_000L
        private const val LICENSE_REFRESH_INTERVAL_MS = 3_000L
    }
}

private fun formatByteCount(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit += 1
    }
    return String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
}

