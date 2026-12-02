package com.lanphotonas.app.ui

import android.Manifest
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lanphotonas.app.MediaViewerUiState
import com.lanphotonas.app.MediaViewerViewModel
import com.lanphotonas.app.i18n.AppLanguage
import com.lanphotonas.app.i18n.AppStrings
import com.lanphotonas.app.i18n.LocalAppStrings
import com.lanphotonas.app.i18n.RuntimeI18n
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    items: List<UnifiedMedia>,
    initialIndex: Int,
    onClose: () -> Unit,
) {
    if (items.isEmpty()) {
        onClose()
        return
    }
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, items.lastIndex),
        pageCount = { items.size },
    )
    val current = items[pagerState.currentPage]
    val viewerViewModel: MediaViewerViewModel = viewModel()
    val viewerState by viewerViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingDownload by remember { mutableStateOf<UnifiedMedia?>(null) }
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = pendingDownload
        pendingDownload = null
        if (granted && pending != null) viewerViewModel.download(pending)
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var detailsVisible by remember { mutableStateOf(false) }
    val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    BackHandler(onBack = onClose)

    LaunchedEffect(current.key) {
        viewerViewModel.preparePreview(current)
    }
    LaunchedEffect(viewerState.messageToken) {
        if (viewerState.messageToken > 0L) {
            Toast.makeText(context, viewerState.message, Toast.LENGTH_SHORT).show()
            viewerViewModel.clearMessage()
        }
    }
    LaunchedEffect(viewerState.error) {
        if (viewerState.error.isNotBlank()) {
            Toast.makeText(context, viewerState.error, Toast.LENGTH_SHORT).show()
            viewerViewModel.clearError()
        }
    }
    val previewSource = viewerState.previewByKey[current.key]
    val checkingLocal =
        current.key in viewerState.checkingKeys || previewSource == null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090B0A))
            .pointerInput(Unit) {
                detectTapGestures {
                    controlsVisible = !controlsVisible
                }
            },
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val media = items[page]
            if (media.mediaType == "video") {
                VideoPage(
                    media = media,
                    active = page == pagerState.currentPage,
                    preferredLocalUri = localUriFor(media, viewerState),
                    remoteRawUrl = remoteUrlFor(media, viewerState),
                )
            } else {
                PhotoPage(
                    media = media,
                    preferredLocalUri = localUriFor(media, viewerState),
                    remoteRawUrl = remoteUrlFor(media, viewerState),
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TopMediaBar(
                media = current,
                pageIndex = pagerState.currentPage,
                pageCount = items.size,
                onBack = onClose,
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            BottomMediaActionBar(
                media = current,
                viewerState = viewerState,
                checkingLocal = checkingLocal,
                localExists = previewSource?.isLocalAvailable == true,
                onDownload = {
                    if (
                        Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingDownload = current
                        storagePermissionLauncher.launch(
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        )
                    } else {
                        viewerViewModel.download(current)
                    }
                },
                onDetails = { detailsVisible = true },
            )
        }
    }

    if (detailsVisible) {
        ModalBottomSheet(
            onDismissRequest = { detailsVisible = false },
            sheetState = detailSheetState,
            containerColor = Color(0xFFF7F8F4),
        ) {
            MediaDetailsSheet(media = current)
        }
    }
}

@Composable
private fun TopMediaBar(
    media: UnifiedMedia,
    pageIndex: Int,
    pageCount: Int,
    onBack: () -> Unit,
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.84f), Color.Transparent),
                ),
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.3f)),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = strings["viewer.back"],
                tint = Color.White,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        ) {
            Text(
                formatTakenAt(media.takenAtMillis, strings.language),
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StorageBadge(media)
                Text(
                    "${pageIndex + 1} / $pageCount",
                    color = Color.White.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun StorageBadge(media: UnifiedMedia) {
    val strings = LocalAppStrings.current
    val label = when (media.state) {
        UnifiedMediaState.LOCAL_ONLY -> strings["viewer.localPhone"]
        UnifiedMediaState.BACKED_UP_MAC -> strings["viewer.localComputer"]
        UnifiedMediaState.ARCHIVED_DISK_ONLINE ->
            media.diskName ?: strings["viewer.mobileDisk"]
        UnifiedMediaState.ARCHIVED_DISK_OFFLINE ->
            "${media.diskName ?: strings["viewer.mobileDisk"]} · ${strings["common.offline"]}"
    }
    Surface(
        color = Color.White.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                when (media.state) {
                    UnifiedMediaState.LOCAL_ONLY -> Icons.Rounded.Phone
                    UnifiedMediaState.BACKED_UP_MAC -> Icons.Rounded.CheckCircle
                    UnifiedMediaState.ARCHIVED_DISK_ONLINE,
                    UnifiedMediaState.ARCHIVED_DISK_OFFLINE ->
                        Icons.AutoMirrored.Rounded.List
                },
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.82f),
                modifier = Modifier.size(11.dp),
            )
            Text(
                label,
                color = Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun BottomMediaActionBar(
    media: UnifiedMedia,
    viewerState: MediaViewerUiState,
    checkingLocal: Boolean,
    localExists: Boolean,
    onDownload: () -> Unit,
    onDetails: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val isSaving = viewerState.downloadingKey == media.key
    val progress = viewerState.downloadProgress?.coerceIn(0f, 1f) ?: 0f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 14.dp),
        color = Color.Black.copy(alpha = 0.58f),
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 10.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.07f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.04f),
                        ),
                    ),
                )
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onDownload,
                enabled = !localExists &&
                    !checkingLocal &&
                    !isSaving &&
                    media.remote != null &&
                    media.isAvailable,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD8EBDC),
                    contentColor = Color(0xFF173524),
                    disabledContainerColor = Color.White.copy(alpha = 0.14f),
                    disabledContentColor = Color.White.copy(alpha = 0.7f),
                ),
            ) {
                when {
                    checkingLocal -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color(0xFF173524),
                            strokeWidth = 2.5.dp,
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(strings["viewer.checkingLocal"])
                    }

                    isSaving -> {
                        CircularProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.size(22.dp),
                            color = Color(0xFF173524),
                            trackColor = Color(0xFF173524).copy(alpha = 0.18f),
                            strokeWidth = 2.5.dp,
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(strings.format("viewer.saving", "progress" to (progress * 100).toInt()))
                    }

                    localExists -> {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(strings["viewer.savedLocal"])
                    }

                    media.remote == null -> {
                        Icon(
                            Icons.Rounded.Phone,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(strings["viewer.localPhone"])
                    }

                    !media.isAvailable -> {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(strings["viewer.unavailable"])
                    }

                    else -> {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            if (media.fileSize > 0L) {
                                strings.format(
                                    "viewer.saveOriginalSize",
                                    "size" to formatBytes(media.fileSize),
                                )
                            } else {
                                strings["viewer.saveOriginal"]
                            },
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onDetails,
                modifier = Modifier.height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Color.White,
                ),
            ) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(strings["viewer.details"])
            }
        }
    }
}

@Composable
private fun MediaDetailsSheet(media: UnifiedMedia) {
    val strings = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .padding(bottom = 30.dp),
    ) {
        Text(
            strings["viewer.mediaDetails"],
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            media.fileName,
            modifier = Modifier.padding(top = 6.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 18.dp))
        DetailRow(
            strings["viewer.takenAt"],
            formatTakenAt(media.takenAtMillis, strings.language),
        )
        DetailRow(
            strings["viewer.resolution"],
            if (media.remote != null && media.remote.width > 0 && media.remote.height > 0) {
                "${media.remote.width} × ${media.remote.height}"
            } else {
                strings["common.unknown"]
            },
        )
        DetailRow(strings["viewer.fileSize"], formatBytes(media.fileSize))
        DetailRow(strings["viewer.folder"], media.folderName ?: strings["viewer.uncategorized"])
        DetailRow(strings["viewer.storageLocation"], storageLocationLabel(media, strings))
        DetailRow(
            strings["viewer.physicalPath"],
            media.remote?.relativePath ?: media.localUri ?: strings["common.unknown"],
            isMonospace = true,
        )
        if (media.mediaType == "video" && (media.remote?.duration ?: 0.0) > 0.0) {
            DetailRow(strings["viewer.duration"], formatDuration(media.remote?.duration ?: 0.0))
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    isMonospace: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            label,
            modifier = Modifier.width(78.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            value,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurface,
            style = if (isMonospace) {
                MaterialTheme.typography.bodySmall.copy(
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                )
            } else {
                MaterialTheme.typography.bodyMedium
            },
        )
    }
}

@Composable
private fun PhotoPage(
    media: UnifiedMedia,
    preferredLocalUri: Uri?,
    remoteRawUrl: String?,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var fullLoaded by remember(media.key) { mutableStateOf(false) }
    var loadError by remember(media.key, preferredLocalUri, remoteRawUrl) {
        mutableStateOf<String?>(null)
    }
    val localRequest = remember(preferredLocalUri) {
        preferredLocalUri?.let { uri ->
            ImageRequest.Builder(context)
                .data(uri)
                .size(2048)
                .allowHardware(false)
                .crossfade(false)
                .build()
        }
    }
    val remoteRequest = remember(remoteRawUrl, media.key) {
        remoteRawUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(2048)
                .allowHardware(false)
                .crossfade(true)
                .build()
        }
    }
    val thumbnailRequest = remember(media.thumbnailUrl, media.key) {
        media.thumbnailUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(600)
                .allowHardware(false)
                .crossfade(false)
                .build()
        }
    }

    fun reportError(error: String) {
        loadError = error
        Log.e("MediaViewer", "Failed to load ${media.fileName}: $error")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (localRequest != null) {
            // The phone copy is authoritative and avoids fetching the original
            // from the computer while the same content already exists locally.
            AsyncImage(
                model = localRequest,
                contentDescription = media.fileName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                onError = { result ->
                    reportError(
                        result.result.throwable.localizedMessage
                            ?: strings["viewer.unavailable"],
                    )
                },
            )
        } else {
            AsyncImage(
                model = thumbnailRequest,
                contentDescription = media.fileName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            if (media.isAvailable && remoteRequest != null) {
                AsyncImage(
                    model = remoteRequest,
                    contentDescription = media.fileName,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    alpha = if (fullLoaded) 1f else 0f,
                    onSuccess = { fullLoaded = true },
                    onError = { result ->
                        reportError(
                            result.result.throwable.localizedMessage
                                ?: strings["viewer.imageFailed"],
                        )
                    },
                )
            } else if (media.state == UnifiedMediaState.ARCHIVED_DISK_OFFLINE) {
                DiskOfflineOverlay(media)
            } else {
                UnavailableOverlay()
            }
        }
        loadError?.let { message ->
            ImageLoadFailureOverlay(message)
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoPage(
    media: UnifiedMedia,
    active: Boolean,
    preferredLocalUri: Uri?,
    remoteRawUrl: String?,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val localRaw = preferredLocalUri
    val playableUri = localRaw ?: remoteRawUrl?.let(Uri::parse)
    if (playableUri == null || (!media.isAvailable && localRaw == null)) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            if (media.state == UnifiedMediaState.ARCHIVED_DISK_OFFLINE) {
                DiskOfflineOverlay(media)
            } else {
                UnavailableOverlay()
            }
        }
        return
    }

    val player = remember(media.key, playableUri) {
        ExoPlayer.Builder(context)
            .build()
            .apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .setUsage(C.USAGE_MEDIA)
                        .build(),
                    true,
                )
                setMediaItem(MediaItem.fromUri(playableUri))
                prepare()
            }
    }
    var playerError by remember(media.key, playableUri) {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(active) {
        player.playWhenReady = active
        if (!active) player.pause()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        player.pause()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (active) player.playWhenReady = true
    }
    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                playerError = error.localizedMessage ?: strings["viewer.videoFailed"]
                Log.e("MediaViewer", "Video load failed: ${media.fileName}", error)
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.stop()
            player.release()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    this.player = player
                    useController = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { it.player = player },
        )
        playerError?.let { ImageLoadFailureOverlay(it) }
    }
}

@Composable
private fun ImageLoadFailureOverlay(message: String) {
    val strings = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Rounded.Warning,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.8f),
            )
            Text(
                "${strings["viewer.imageFailed"]}: $message",
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun DiskOfflineOverlay(media: UnifiedMedia) {
    val strings = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Rounded.Warning,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.74f),
            modifier = Modifier.size(36.dp),
        )
        Text(
            strings.format(
                "viewer.diskOffline",
                "name" to (media.diskName ?: strings["common.unknown"]),
            ),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            strings["viewer.connectComputer"],
            color = Color.White.copy(alpha = 0.6f),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun UnavailableOverlay() {
    val strings = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Rounded.Warning,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.72f),
            modifier = Modifier.size(36.dp),
        )
        Text(
            strings["viewer.unavailable"],
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            strings["viewer.thumbnailHint"],
            color = Color.White.copy(alpha = 0.6f),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun storageLocationLabel(
    media: UnifiedMedia,
    strings: AppStrings,
): String = when (media.state) {
    UnifiedMediaState.LOCAL_ONLY -> strings["viewer.localPhone"]
    UnifiedMediaState.BACKED_UP_MAC -> strings["viewer.localComputer"]
    UnifiedMediaState.ARCHIVED_DISK_ONLINE ->
        media.diskName ?: strings["viewer.mobileDisk"]
    UnifiedMediaState.ARCHIVED_DISK_OFFLINE ->
        "${media.diskName ?: strings["viewer.mobileDisk"]} (${strings["common.notConnected"]})"
}

private fun localUriFor(
    media: UnifiedMedia,
    state: MediaViewerUiState,
): Uri? {
    val source = state.previewByKey[media.key]
    if (source != null) return source.resolvedLocalUri
    return media.localUri
        ?.let(Uri::parse)
        ?.takeIf { it.scheme == "content" }
}

private fun remoteUrlFor(
    media: UnifiedMedia,
    state: MediaViewerUiState,
): String? = state.previewByKey[media.key]?.remoteRawUrl ?: media.rawUrl

private fun formatTakenAt(timestampMillis: Long, language: AppLanguage): String {
    if (timestampMillis <= 0L) {
        return RuntimeI18n.get("viewer.takenUnknown")
    }
    return Instant.ofEpochMilli(timestampMillis)
        .atZone(ZoneId.systemDefault())
        .format(
            if (language == AppLanguage.ZH) {
                TAKEN_AT_FORMATTER
            } else {
                TAKEN_AT_FORMATTER_EN
            },
        )
}

private fun formatDuration(durationSeconds: Double): String {
    val totalSeconds = durationSeconds.toLong().coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

private val TAKEN_AT_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)
private val TAKEN_AT_FORMATTER_EN: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm", Locale.US)
