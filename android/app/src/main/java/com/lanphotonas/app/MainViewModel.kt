package com.lanphotonas.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lanphotonas.app.data.BACKUP_BACKED_UP
import com.lanphotonas.app.network.ArchiveRuleCreate
import com.lanphotonas.app.network.MediaFolderDto
import com.lanphotonas.app.network.AuthSession
import com.lanphotonas.app.network.AuthUser
import com.lanphotonas.app.network.ConnectionState
import com.lanphotonas.app.network.ServerLicenseStatus
import com.lanphotonas.app.i18n.AppLanguage
import com.lanphotonas.app.i18n.AppStrings
import com.lanphotonas.app.i18n.RuntimeI18n
import com.lanphotonas.app.ui.UnifiedMedia
import com.lanphotonas.app.ui.mergeFolderTimeline
import com.lanphotonas.app.ui.mergeTimeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val endpoints: List<NsdDiscoveryHelper.Endpoint> = emptyList(),
    val activeServerUrl: String = "",
    val manualAddress: String = "",
    val discovering: Boolean = false,
    val busy: Boolean = false,
    val progress: MediaSyncProgress? = null,
    val scanned: Int = 0,
    val hashesComputed: Int = 0,
    val backedUpCount: Int = 0,
    val pendingUploadCount: Int = 0,
    val timeline: List<UnifiedMedia> = emptyList(),
    val timelineLoading: Boolean = false,
    val timelineError: String = "",
    val galleryMode: GalleryMode = GalleryMode.TIMELINE,
    val folders: List<MediaFolderDto> = emptyList(),
    val foldersLoading: Boolean = false,
    val foldersError: String = "",
    val selectedFolder: MediaFolderDto? = null,
    val folderItems: List<UnifiedMedia> = emptyList(),
    val folderDetailLoading: Boolean = false,
    val message: String = "",
    val error: String = "",
    val authUsers: List<AuthUser> = emptyList(),
    val authUsersLoading: Boolean = false,
    val loginBusy: Boolean = false,
    val authError: String = "",
    val connectionState: ConnectionState = ConnectionState.Disconnected(
        endpoint = null,
        reason = RuntimeI18n.get("connection.waiting"),
    ),
    val showConnectionFallback: Boolean = false,
    val licenseStatus: ServerLicenseStatus = ServerLicenseStatus(),
    val licenseLoading: Boolean = false,
    val licenseError: String = "",
)

enum class GalleryMode {
    TIMELINE,
    FOLDERS,
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as LanPhotoApplication).container
    private val dao = container.database.localMediaDao()
    private val authStore = container.authStore
    private val preferences = application.getSharedPreferences(
        PREFS_NAME,
        Application.MODE_PRIVATE,
    )
    private val connectionManager = container.connectionManager
    private val licenseManager = container.serverLicenseManager
    private val timelineMutex = Mutex()
    private val localization = container.localization
    val language = localization.language
    private var fallbackJob: kotlinx.coroutines.Job? = null

    private val _uiState = MutableStateFlow(
        MainUiState(
            manualAddress = preferences.getString(KEY_MANUAL_ADDRESS, "").orEmpty(),
            endpoints = listOfNotNull(connectionManager.endpoint.value),
            activeServerUrl = connectionManager.endpoint.value?.baseUrl.orEmpty(),
            discovering = connectionManager.discovering.value,
            connectionState = connectionManager.state.value,
        ),
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
    val authSession: StateFlow<AuthSession?> = authStore.session

    fun stringsFor(language: AppLanguage): AppStrings =
        localization.stringsFor(language)

    fun setLanguage(language: AppLanguage) {
        localization.setLanguage(language)
    }

    init {
        observeConnection()
        observeAuthSession()
        observeLicenseStatus()
        viewModelScope.launch {
            val pending = dao.getPendingUploads()
            val backed = dao.backedUpCount()
            _uiState.update {
                it.copy(
                    pendingUploadCount = pending.size,
                    backedUpCount = backed,
                )
            }
        }
    }

    fun selectServer(baseUrl: String) {
        _uiState.update {
            it.copy(
                activeServerUrl = baseUrl,
                message = RuntimeI18n.format("server.selected", "url" to baseUrl),
            )
        }
        if (authStore.session.value == null) loadAuthUsers()
        else refreshTimeline()
    }

    fun updateManualAddress(value: String) {
        _uiState.update { it.copy(manualAddress = value) }
    }

    fun saveManualServer() {
        val raw = _uiState.value.manualAddress
        viewModelScope.launch {
            runCatching {
                connectionManager.connectManually(raw)
            }.onSuccess { endpoint ->
                preferences.edit().putString(KEY_MANUAL_ADDRESS, raw).apply()
                _uiState.update {
                    it.copy(
                        endpoints = listOf(endpoint),
                        activeServerUrl = endpoint.baseUrl,
                        error = "",
                    message = RuntimeI18n.get("server.manualSaved"),
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(error = error.message ?: RuntimeI18n.get("server.invalidManual"))
                }
            }
        }
    }

    fun loadAuthUsers() {
        val baseUrl = _uiState.value.activeServerUrl
        if (baseUrl.isBlank()) {
            _uiState.update {
                it.copy(authError = RuntimeI18n.get("server.selectFirst"))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(authUsersLoading = true, authError = "")
            }
            try {
                val users = container.api.listUsers(baseUrl)
                _uiState.update {
                    it.copy(authUsers = users, authUsersLoading = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        authUsersLoading = false,
                        authError = error.message ?: RuntimeI18n.get("server.authUsersFailed"),
                    )
                }
            }
        }
    }

    fun login(username: String, pin: String) {
        val baseUrl = _uiState.value.activeServerUrl
        if (baseUrl.isBlank()) {
            _uiState.update { it.copy(authError = RuntimeI18n.get("server.selectFirst")) }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(loginBusy = true, authError = "")
            }
            try {
                val response = container.api.login(baseUrl, username, pin)
                authStore.save(response.accessToken, response.user)
                _uiState.update { it.copy(loginBusy = false) }
                licenseManager.refresh(baseUrl)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        loginBusy = false,
                        authError = error.message ?: RuntimeI18n.get("server.loginFailed"),
                    )
                }
            }
        }
    }

    fun switchAccount() {
        // Clearing the session also resets WorkManager and account-scoped marks
        // through observeAuthSession before the login screen is shown.
        authStore.clear()
    }

    suspend fun connectServer(address: String): Result<NsdDiscoveryHelper.Endpoint> =
        runCatching {
            connectionManager.connectManually(address)
        }

    fun refreshTimeline() {
        val baseUrl = _uiState.value.activeServerUrl
        if (baseUrl.isBlank()) {
            _uiState.update { it.copy(error = RuntimeI18n.get("server.selectRequired")) }
            return
        }
        if (authStore.session.value == null) return
        viewModelScope.launch {
            loadTimeline(baseUrl)
        }
    }

    fun refreshLicenseStatus() {
        val baseUrl = _uiState.value.activeServerUrl
        if (baseUrl.isBlank() || authStore.session.value == null) return
        viewModelScope.launch {
            licenseManager.refresh(baseUrl)
        }
    }

    fun setGalleryMode(mode: GalleryMode) {
        _uiState.update {
            it.copy(
                galleryMode = mode,
                selectedFolder = if (mode == GalleryMode.TIMELINE) null else it.selectedFolder,
                folderItems = if (mode == GalleryMode.TIMELINE) emptyList() else it.folderItems,
            )
        }
        if (mode == GalleryMode.FOLDERS) refreshFolders()
    }

    fun refreshFolders() {
        val baseUrl = _uiState.value.activeServerUrl
        if (baseUrl.isBlank() || authStore.session.value == null) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(foldersLoading = true, foldersError = "")
            }
            try {
                val folders = container.api.getMediaFolders(baseUrl)
                _uiState.update {
                    it.copy(folders = folders, foldersLoading = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        foldersLoading = false,
                        foldersError = error.message ?: RuntimeI18n.get("server.folderLoadFailed"),
                    )
                }
            }
        }
    }

    fun openFolder(folder: MediaFolderDto) {
        val baseUrl = _uiState.value.activeServerUrl
        if (baseUrl.isBlank() || folder.folderName.isBlank()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedFolder = folder,
                    folderDetailLoading = true,
                    folderItems = emptyList(),
                )
            }
            try {
                val remote = container.api.getFolderTimeline(
                    baseUrl,
                    folder.folderName.trim(),
                )
                val local = dao.getAllIndexedMedia()
                _uiState.update {
                    it.copy(
                        // A custom event folder cannot be inferred for phone-only
                        // media. Folder details therefore use only the media
                        // explicitly returned for this server-side folder.
                        folderItems = mergeFolderTimeline(local, remote, baseUrl),
                        folderDetailLoading = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        folderDetailLoading = false,
                        error = error.message ?: RuntimeI18n.get("server.folderMediaFailed"),
                    )
                }
            }
        }
    }

    fun closeFolder() {
        _uiState.update {
            it.copy(selectedFolder = null, folderItems = emptyList())
        }
    }

    fun createEventArchiveRule(
        folderName: String,
        startDate: String,
        endDate: String,
        applyImmediately: Boolean,
    ) {
        val baseUrl = _uiState.value.activeServerUrl
        if (baseUrl.isBlank()) {
            _uiState.update { it.copy(error = RuntimeI18n.get("server.selectFirst")) }
            return
        }
        viewModelScope.launch {
            try {
                container.api.createArchiveRule(
                    baseUrl,
                    ArchiveRuleCreate(
                        folderName = folderName.trim(),
                        startDate = startDate,
                        endDate = endDate,
                        applyImmediately = applyImmediately,
                    ),
                )
                _uiState.update {
                    it.copy(
                        message = RuntimeI18n.format(
                            "server.ruleCreated",
                            "folder" to folderName,
                        ),
                    )
                }
                if (applyImmediately) delay(900)
                refreshFolders()
                loadTimeline(baseUrl)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(error = error.message ?: RuntimeI18n.get("server.ruleCreateFailed"))
                }
            }
        }
    }

    fun scanMedia() {
        if (_uiState.value.busy) return
        val baseUrl = _uiState.value.activeServerUrl
        if (baseUrl.isBlank()) {
            _uiState.update { it.copy(error = RuntimeI18n.get("server.selectRequired")) }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    error = "",
                    message = RuntimeI18n.get("server.scanning"),
                )
            }
            try {
                val result = container.scanner.syncBackupState(
                    baseUrl = baseUrl,
                ) { progress ->
                    _uiState.update { it.copy(progress = progress) }
                }
                val pending = dao.getPendingUploads()
                _uiState.update {
                    it.copy(
                        scanned = result.scanned,
                        hashesComputed = result.hashesComputed,
                        backedUpCount = result.backedUpHashes.size,
                        pendingUploadCount = pending.size,
                        message = RuntimeI18n.format(
                            "server.scanComplete",
                            "scanned" to result.scanned,
                            "backedUp" to result.backedUpHashes.size,
                        ),
                    )
                }
                loadTimeline(baseUrl)
                refreshFolders()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        error = error.message ?: RuntimeI18n.get("server.scanFailed"),
                    )
                }
            } finally {
                _uiState.update { it.copy(busy = false) }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = "", error = "") }
    }

    private fun observeConnection() {
        viewModelScope.launch {
            connectionManager.endpoint.collect { endpoint ->
                _uiState.update { state ->
                    val active = endpoint?.baseUrl.orEmpty()
                    if (active.isBlank()) licenseManager.reset()
                    state.copy(
                        endpoints = listOfNotNull(endpoint),
                        activeServerUrl = active,
                    )
                }
            }
        }
        viewModelScope.launch {
            var wasConnected = connectionManager.state.value is ConnectionState.Connected
            connectionManager.state.collect { connection ->
                if (connection is ConnectionState.Connected) {
                    fallbackJob?.cancel()
                    fallbackJob = null
                }
                _uiState.update {
                    it.copy(
                        connectionState = connection,
                        endpoints = listOfNotNull(connection.endpoint),
                        activeServerUrl = connection.endpoint?.baseUrl.orEmpty(),
                        showConnectionFallback =
                            if (connection is ConnectionState.Connected) {
                                false
                            } else {
                                it.showConnectionFallback
                            },
                    )
                }
                val isConnected = connection is ConnectionState.Connected
                if (isConnected && !wasConnected) {
                    if (authStore.session.value == null) {
                        loadAuthUsers()
                    } else {
                        refreshLicenseStatus()
                        refreshTimeline()
                        if (_uiState.value.galleryMode == GalleryMode.FOLDERS) {
                            refreshFolders()
                        }
                    }
                }
                wasConnected = isConnected
            }
        }
        viewModelScope.launch {
            connectionManager.discovering.collect { discovering ->
                _uiState.update { it.copy(discovering = discovering) }
                if (discovering) scheduleConnectionFallback()
            }
        }
    }

    private fun scheduleConnectionFallback() {
        if (fallbackJob?.isActive == true) return
        fallbackJob = viewModelScope.launch {
            delay(CONNECTION_FALLBACK_DELAY_MS)
            if (connectionManager.state.value !is ConnectionState.Connected) {
                _uiState.update { it.copy(showConnectionFallback = true) }
            }
        }
    }

    private fun observeAuthSession() {
        var previousUserId: Long? = authSession.value?.user?.id
        viewModelScope.launch {
            authSession.collect { session ->
                val nextUserId = session?.user?.id
                if (nextUserId == null && previousUserId != null) {
                    container.uploadManager.resetForAccountSwitch()
                    dao.resetAccountBackupState()
                    _uiState.update {
                        it.copy(
                            timeline = emptyList(),
                            folders = emptyList(),
                            folderItems = emptyList(),
                            selectedFolder = null,
                            backedUpCount = 0,
                            pendingUploadCount = 0,
                            galleryMode = GalleryMode.TIMELINE,
                        )
                    }
                }
                if (nextUserId != null && previousUserId == null) {
                    // First login on an upgraded client: old backup marks were
                    // not account-scoped and must be revalidated for this user.
                    container.uploadManager.resetForAccountSwitch()
                    dao.resetAccountBackupState()
                }
                previousUserId = nextUserId
                if (
                    nextUserId != null &&
                    connectionManager.state.value is ConnectionState.Connected
                ) {
                    loadAuthUsersForDisplay()
                    val baseUrl = _uiState.value.activeServerUrl
                    if (baseUrl.isNotBlank()) {
                        licenseManager.refresh(baseUrl)
                        loadTimeline(baseUrl)
                    }
                }
            }
        }
    }

    private fun observeLicenseStatus() {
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

    private suspend fun loadAuthUsersForDisplay() {
        val baseUrl = _uiState.value.activeServerUrl
        if (baseUrl.isBlank()) return
        runCatching { container.api.listUsers(baseUrl) }
            .onSuccess { users ->
                _uiState.update { it.copy(authUsers = users, authError = "") }
            }
    }

    private suspend fun loadTimeline(baseUrl: String) = timelineMutex.withLock {
        _uiState.update {
            it.copy(timelineLoading = true, timelineError = "", error = "")
        }
        try {
            val local = dao.getAllIndexedMedia()
            val remote = try {
                container.api.getAllTimeline(baseUrl)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(timelineError = error.message ?: RuntimeI18n.get("server.timelineLoadFailed"))
                }
                emptyList()
            }
            val merged = mergeTimeline(local, remote, baseUrl)
            _uiState.update {
                it.copy(
                    timeline = merged,
                    timelineLoading = false,
                    pendingUploadCount = local.count {
                        it.backupState != BACKUP_BACKED_UP
                    },
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _uiState.update {
                it.copy(
                    timelineLoading = false,
                    timelineError = error.message ?: RuntimeI18n.get("server.timelineFailed"),
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
    }

    companion object {
        private const val PREFS_NAME = "lanphoto_server"
        private const val KEY_MANUAL_ADDRESS = "manual_address"
        private const val CONNECTION_FALLBACK_DELAY_MS = 5_000L
    }
}


