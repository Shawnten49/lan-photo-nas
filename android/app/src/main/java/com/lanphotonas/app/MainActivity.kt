package com.lanphotonas.app

import android.Manifest
import android.app.Activity
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.StrictMode
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.lanphotonas.app.network.AuthUser
import com.lanphotonas.app.ui.BackupCenterScreen
import com.lanphotonas.app.ui.FolderDetailScreen
import com.lanphotonas.app.ui.FolderListScreen
import com.lanphotonas.app.ui.MediaViewerScreen
import com.lanphotonas.app.ui.LoginScreen
import com.lanphotonas.app.ui.ServerConfigMode
import com.lanphotonas.app.ui.ServerConfigScreen
import com.lanphotonas.app.ui.TimelineScreen
import com.lanphotonas.app.ui.UnifiedMedia
import com.lanphotonas.app.upload.UploadTaskUi
import com.lanphotonas.app.i18n.LocalAppStrings
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val backupViewModel: BackupViewModel by viewModels()
    private var showPermissionRationale by mutableStateOf(false)

    private val scanPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.scanMedia()
    }
    private val deleteRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        backupViewModel.onDeleteResult(result.resultCode == Activity.RESULT_OK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableStrictModeForDebug()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface {
                    val state by viewModel.uiState.collectAsStateWithLifecycle()
                    val backupState by backupViewModel.uiState.collectAsStateWithLifecycle()
                    val session by viewModel.authSession.collectAsStateWithLifecycle()
                    val language by viewModel.language.collectAsStateWithLifecycle()
                    var serverConfigMode by remember {
                        mutableStateOf<ServerConfigMode?>(null)
                    }
                    LaunchedEffect(session) {
                        if (session == null) backupViewModel.resetForAccountSwitch()
                    }
                    val activeSession = session
                    val configMode = serverConfigMode
                    CompositionLocalProvider(
                        LocalAppStrings provides viewModel.stringsFor(language),
                    ) {
                        val strings = LocalAppStrings.current
                        if (showPermissionRationale) {
                            AlertDialog(
                                onDismissRequest = {
                                    showPermissionRationale = false
                                },
                                title = {
                                    Text(strings["native.android.appName"])
                                },
                                text = {
                                    Text(
                                        strings[
                                            "native.android.mediaRationale"
                                        ],
                                    )
                                },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            showPermissionRationale = false
                                            launchScanPermissions()
                                        },
                                    ) {
                                        Text(
                                            strings[
                                                "native.android.permissionContinue"
                                            ],
                                        )
                                    }
                                },
                                dismissButton = {
                                    TextButton(
                                        onClick = {
                                            showPermissionRationale = false
                                        },
                                    ) {
                                        Text(
                                            strings[
                                                "native.android.permissionNotNow"
                                            ],
                                        )
                                    }
                                },
                            )
                        }
                        if (configMode != null) {
                            ServerConfigScreen(
                                state = state,
                                currentUser = activeSession?.user,
                                initialMode = configMode,
                                language = language,
                                onLanguageChange = viewModel::setLanguage,
                                onBack = { serverConfigMode = null },
                                onConnect = viewModel::connectServer,
                                onConnected = { serverConfigMode = null },
                                onRefreshLicense = viewModel::refreshLicenseStatus,
                                onSwitchAccount = {
                                    backupViewModel.resetForAccountSwitch()
                                    viewModel.switchAccount()
                                    serverConfigMode = null
                                },
                            )
                        } else if (activeSession == null) {
                            LoginScreen(
                                state = state,
                                onReloadUsers = viewModel::loadAuthUsers,
                                onLogin = viewModel::login,
                                onOpenServerConfig = { serverConfigMode = it },
                            )
                        } else {
                            AppContent(
                            state = state,
                            backupState = backupState,
                            currentUser = activeSession.user,
                            onOpenServerConfig = { serverConfigMode = it },
                            onRefreshTimeline = {
                                viewModel.refreshTimeline()
                                requestScanPermissions()
                            },
                            onStartOrPauseBackup = {
                                backupViewModel.startOrPause(state.activeServerUrl)
                            },
                            onRetryAllBackups = {
                                backupViewModel.retryAll(state.activeServerUrl)
                            },
                            onRetryBackupTask = { task ->
                                backupViewModel.retryTask(task, state.activeServerUrl)
                            },
                            onSkipBackupTask = backupViewModel::skipTask,
                            onDeleteBackupTask = backupViewModel::requestDeleteTask,
                            onClearBackupMessage = backupViewModel::clearMessage,
                            onBackupScreenOpened = {
                                backupViewModel.refreshPendingCounts(state.activeServerUrl)
                            },
                            onBackupCompleted = {
                                viewModel.refreshTimeline()
                                viewModel.refreshFolders()
                                viewModel.refreshLicenseStatus()
                            },
                            onReleaseSpace = backupViewModel::requestReleaseSpace,
                            onDismissLicensePrompt = backupViewModel::dismissLicensePrompt,
                            onSetGalleryMode = viewModel::setGalleryMode,
                            onOpenFolder = viewModel::openFolder,
                            onCloseFolder = viewModel::closeFolder,
                            onCreateRule = viewModel::createEventArchiveRule,
                            onClearMessage = viewModel::clearMessage,
                            onLaunchDeleteRequest = { intentSender ->
                                backupViewModel.consumeDeleteIntent()
                                deleteRequestLauncher.launch(
                                    IntentSenderRequest.Builder(intentSender).build(),
                                )
                            },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun requestScanPermissions() {
        val missing = requiredScanPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            showPermissionRationale = true
        } else {
            launchScanPermissions()
        }
    }

    private fun requiredScanPermissions(): List<String> =
        (
            MediaPermissions.requiredPermissions(true, true) +
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    listOf(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    emptyList()
                }
            ).distinct()

    private fun launchScanPermissions() {
        scanPermissionLauncher.launch(requiredScanPermissions().toTypedArray())
    }

    private fun enableStrictModeForDebug() {
        if (!BuildConfig.DEBUG) return
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .detectCustomSlowCalls()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedRegistrationObjects()
                .penaltyLog()
                .build(),
        )
    }

}

private enum class AppPage {
    TIMELINE,
    BACKUP,
}

@Composable
private fun AppContent(
    state: MainUiState,
    backupState: BackupUiState,
    currentUser: AuthUser,
    onOpenServerConfig: (ServerConfigMode) -> Unit,
    onRefreshTimeline: () -> Unit,
    onStartOrPauseBackup: () -> Unit,
    onRetryAllBackups: () -> Unit,
    onRetryBackupTask: (UploadTaskUi) -> Unit,
    onSkipBackupTask: (UploadTaskUi) -> Unit,
    onDeleteBackupTask: (UploadTaskUi) -> Unit,
    onClearBackupMessage: () -> Unit,
    onBackupScreenOpened: () -> Unit,
    onBackupCompleted: () -> Unit,
    onReleaseSpace: () -> Unit,
    onDismissLicensePrompt: () -> Unit,
    onSetGalleryMode: (GalleryMode) -> Unit,
    onOpenFolder: (com.lanphotonas.app.network.MediaFolderDto) -> Unit,
    onCloseFolder: () -> Unit,
    onCreateRule: (String, String, String, Boolean) -> Unit,
    onClearMessage: () -> Unit,
    onLaunchDeleteRequest: (IntentSender) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(AppPage.TIMELINE) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var viewerItems by remember { mutableStateOf<List<UnifiedMedia>>(emptyList()) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(backupState.deleteIntentSender) {
        backupState.deleteIntentSender?.let(onLaunchDeleteRequest)
    }
    LaunchedEffect(state.error, state.message, backupState.error, backupState.message) {
        val message = backupState.error
            .ifBlank { backupState.message }
            .ifBlank { state.error }
            .ifBlank { state.message }
        if (message.isNotBlank()) {
            snackbarHostState.showSnackbar(message)
            onClearMessage()
            onClearBackupMessage()
        }
    }
    LaunchedEffect(backupState.completedCount) {
        if (backupState.completedCount > 0) {
            delay(1_500)
            onBackupCompleted()
        }
    }
    LaunchedEffect(page) {
        if (page == AppPage.BACKUP) onBackupScreenOpened()
    }

    if (viewerIndex != null && viewerItems.isNotEmpty()) {
        Box(Modifier.fillMaxSize()) {
            MediaViewerScreen(
                items = viewerItems,
                initialIndex = viewerIndex ?: 0,
                onClose = {
                    viewerIndex = null
                    viewerItems = emptyList()
                },
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp),
            )
        }
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Surface(tonalElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            currentUser.displayName,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            "@${currentUser.username}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { onOpenServerConfig(ServerConfigMode.HOME) },
                    ) {
                        Text(LocalAppStrings.current["nav.settings"])
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = page == AppPage.TIMELINE,
                    onClick = { page = AppPage.TIMELINE },
                    icon = {
                        Icon(
                            Icons.Rounded.Home,
                            contentDescription = null,
                        )
                    },
                    label = { Text(LocalAppStrings.current["nav.timeline"]) },
                )
                NavigationBarItem(
                    selected = page == AppPage.BACKUP,
                    onClick = { page = AppPage.BACKUP },
                    icon = {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                        )
                    },
                    label = { Text(LocalAppStrings.current["nav.backup"]) },
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (page) {
                AppPage.TIMELINE -> TimelineScreen(
                    state = state,
                    onRefresh = onRefreshTimeline,
                    onOpenServerConfig = onOpenServerConfig,
                    onOpenMedia = { items, index ->
                        viewerItems = items
                        viewerIndex = index
                    },
                    modeHeader = {
                        GalleryModeSwitcher(
                            active = state.galleryMode,
                            onSelect = onSetGalleryMode,
                        )
                    },
                    alternateContent = {
                        val folder = state.selectedFolder
                        if (folder != null) {
                            FolderDetailScreen(
                                folder = folder,
                                items = state.folderItems,
                                loading = state.folderDetailLoading,
                                onBack = onCloseFolder,
                                onOpenMedia = { items, index ->
                                    viewerItems = items
                                    viewerIndex = index
                                },
                            )
                        } else {
                            FolderListScreen(
                                baseUrl = state.activeServerUrl,
                                folders = state.folders,
                                loading = state.foldersLoading,
                                error = state.foldersError,
                                onOpenFolder = onOpenFolder,
                                onCreateRule = onCreateRule,
                            )
                        }
                    },
                )
                AppPage.BACKUP -> BackupCenterScreen(
                    state = backupState,
                    onStartOrPause = onStartOrPauseBackup,
                    onRetryAll = onRetryAllBackups,
                    onRetryTask = onRetryBackupTask,
                    onSkipTask = onSkipBackupTask,
                    onDeleteTask = onDeleteBackupTask,
                    onReleaseSpace = onReleaseSpace,
                    onDismissLicensePrompt = onDismissLicensePrompt,
                )
            }
        }
    }
}

@Composable
private fun GalleryModeSwitcher(
    active: GalleryMode,
    onSelect: (GalleryMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        FilterChip(
            selected = active == GalleryMode.TIMELINE,
            onClick = { onSelect(GalleryMode.TIMELINE) },
        label = { Text(LocalAppStrings.current["nav.timeline"]) },
            modifier = Modifier
                .weight(1f)
                .padding(end = 4.dp),
        )
        FilterChip(
            selected = active == GalleryMode.FOLDERS,
            onClick = { onSelect(GalleryMode.FOLDERS) },
        label = { Text(LocalAppStrings.current["nav.folders"]) },
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
        )
    }
}

