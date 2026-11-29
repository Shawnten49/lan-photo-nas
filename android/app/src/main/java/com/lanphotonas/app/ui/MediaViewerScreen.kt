package com.lanphotonas.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.lanphotonas.app.MainUiState

@Composable
fun MediaViewerScreen(
    items: List<UnifiedMedia>,
    initialIndex: Int,
    state: MainUiState,
    onClose: () -> Unit,
    onDownload: (UnifiedMedia) -> Unit,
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
    BackHandler(onBack = onClose)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090B0A)),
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
                )
            } else {
                PhotoPage(media = media)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent),
                    ),
                )
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.28f)),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
            ) {
                Text(
                    current.fileName,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "${pagerState.currentPage + 1} / ${items.size}",
                    color = Color.White.copy(alpha = 0.62f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (current.remote != null) {
                if (state.downloadInProgress == current.fileName) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(
                        onClick = { onDownload(current) },
                        enabled = current.isAvailable,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.28f)),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "下载原图",
                            tint = Color.White,
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                    ),
                )
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val icon = when (current.state) {
                UnifiedMediaState.LOCAL_ONLY -> Icons.Rounded.Phone
                UnifiedMediaState.BACKED_UP_MAC -> Icons.Rounded.CheckCircle
                UnifiedMediaState.ARCHIVED_DISK_ONLINE,
                UnifiedMediaState.ARCHIVED_DISK_OFFLINE -> Icons.AutoMirrored.Rounded.List
            }
            Icon(icon, contentDescription = null, tint = Color.White)
            Text(
                when (current.state) {
                    UnifiedMediaState.LOCAL_ONLY -> "仅手机本地"
                    UnifiedMediaState.BACKED_UP_MAC -> "已备份至 Mac"
                    UnifiedMediaState.ARCHIVED_DISK_ONLINE ->
                        "已归档至 ${current.diskName ?: "移动硬盘"}"
                    UnifiedMediaState.ARCHIVED_DISK_OFFLINE ->
                        "${current.diskName ?: "移动硬盘"} 未连接"
                },
                color = Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.weight(1f))
            if (current.remote != null) {
                Text(
                    "滑动切换",
                    color = Color.White.copy(alpha = 0.44f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun PhotoPage(media: UnifiedMedia) {
    var fullLoaded by remember(media.key) { mutableStateOf(false) }
    val fullModel = media.rawUrl
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = media.thumbnailUrl,
            contentDescription = media.fileName,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )
        if (media.remote != null && media.isAvailable && fullModel != null) {
            AsyncImage(
                model = fullModel,
                contentDescription = media.fileName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                alpha = if (fullLoaded) 1f else 0f,
                onSuccess = { fullLoaded = true },
            )
        } else if (media.state == UnifiedMediaState.ARCHIVED_DISK_OFFLINE) {
            DiskOfflineOverlay(media)
        } else {
            UnavailableOverlay()
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPage(
    media: UnifiedMedia,
    active: Boolean,
) {
    val context = LocalContext.current
    if (!media.isAvailable || media.rawUrl.isNullOrBlank()) {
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

    val player = remember(media.key, media.rawUrl) {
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
                setMediaItem(MediaItem.fromUri(Uri.parse(media.rawUrl)))
                prepare()
            }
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
        onDispose {
            player.stop()
            player.release()
        }
    }

    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                this.player = player
                useController = true
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 40.dp),
        update = { it.player = player },
    )
}

@Composable
private fun DiskOfflineOverlay(media: UnifiedMedia) {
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
            "该原图位于移动硬盘 [${media.diskName ?: "未知硬盘"}]",
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "请将硬盘接入 Mac 后查看",
            color = Color.White.copy(alpha = 0.6f),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun UnavailableOverlay() {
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
            "原文件暂不可用",
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "缩略图仍保存在 Mac 本地，请稍后刷新或检查硬盘状态。",
            color = Color.White.copy(alpha = 0.6f),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

