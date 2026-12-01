package com.lanphotonas.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lanphotonas.app.MainUiState
import com.lanphotonas.app.network.ConnectionState
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TimelineScreen(
    state: MainUiState,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit,
    onOpenServerConfig: (ServerConfigMode) -> Unit,
    onOpenMedia: (List<UnifiedMedia>, Int) -> Unit,
    modeHeader: @Composable () -> Unit = {},
    alternateContent: @Composable () -> Unit = {},
) {
    val groups = remember(state.timeline) { groupByLocalDate(state.timeline) }
    val connectionColor = when (state.connectionState) {
        is ConnectionState.Connected -> Color(0xFF38A169)
        is ConnectionState.Reconnecting -> Color(0xFFD69E2E)
        is ConnectionState.Disconnected -> Color(0xFF9CA3AF)
    }
    val connectionLabel = when (val connection = state.connectionState) {
        is ConnectionState.Connected ->
            "已连接：${connection.endpoint.deviceName.ifBlank { "电脑服务端" }}"
        is ConnectionState.Reconnecting ->
            if (state.discovering) "正在发现电脑服务端…" else "正在重连…"
        is ConnectionState.Disconnected -> connection.reason
    }
    var diskPrompt by remember { mutableStateOf<UnifiedMedia?>(null) }

    if (state.galleryMode == com.lanphotonas.app.GalleryMode.FOLDERS) {
        Column(modifier.fillMaxSize()) {
            modeHeader()
            Box(Modifier.weight(1f)) {
                alternateContent()
            }
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = 18.dp,
            bottom = 28.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                modeHeader()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "时光轴",
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "${state.timeline.size} 项 · 手机与 NAS 合并视图",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SquareIconButton(
                            icon = Icons.Rounded.Refresh,
                            description = "刷新并同步本地媒体",
                            enabled = !state.timelineLoading && !state.busy,
                            onClick = onRefresh,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = state.connectionState !is ConnectionState.Connected,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onOpenServerConfig(ServerConfigMode.HOME)
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = 14.dp,
                                vertical = 12.dp,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (state.discovering) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Box(
                                    Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(connectionColor),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    connectionLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Text(
                                    state.activeServerUrl.ifBlank {
                                        "正在自动寻找同一局域网中的电脑服务端"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = "服务器连接设置",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = state.showConnectionFallback &&
                        state.connectionState !is ConnectionState.Connected,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "未找到电脑服务端？",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = {
                                onOpenServerConfig(ServerConfigMode.SCAN)
                            },
                        ) {
                            Text("扫码连接")
                        }
                        TextButton(
                            onClick = {
                                onOpenServerConfig(ServerConfigMode.MANUAL)
                            },
                        ) {
                            Text("手动输入地址")
                        }
                    }
                }

                if (state.busy || state.progress != null) {
                    Text(
                        state.progress?.let {
                            "${it.phase} ${it.processed}/${it.total} ${it.currentFileName.orEmpty()}"
                        } ?: "正在处理…",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (state.timelineError.isNotBlank()) {
                    Text(
                        state.timelineError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (state.timelineLoading && state.timeline.isEmpty()) {
            items(12) {
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        } else if (groups.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 80.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(42.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("时光轴还是空的")
                    Text(
                        "点击右上角同步按钮扫描手机相册，或连接电脑服务端。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            groups.forEach { group ->
                item(
                    key = "header-${group.date}",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            group.date.format(
                                DateTimeFormatter.ofPattern(
                                    "yyyy年M月d日 EEEE",
                                    Locale.CHINA,
                                ),
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "${group.items.size} 项",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                itemsIndexed(
                    items = group.items,
                    key = { _, item -> item.key },
                ) { _, item ->
                    TimelineMediaCard(
                        media = item,
                        onClick = {
                            if (item.state == UnifiedMediaState.ARCHIVED_DISK_OFFLINE) {
                                diskPrompt = item
                            } else {
                                val index = state.timeline.indexOfFirst {
                                    it.key == item.key
                                }
                                if (index >= 0) onOpenMedia(state.timeline, index)
                            }
                        },
                    )
                }
            }
        }
    }

    diskPrompt?.let { media ->
        AlertDialog(
            onDismissRequest = { diskPrompt = null },
            icon = {
                Icon(
                    Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("移动硬盘未连接") },
            text = {
                Text(
                    "该原图位于移动硬盘 [${media.diskName ?: "未知硬盘"}]，" +
                        "请将硬盘接入电脑后查看。",
                )
            },
            confirmButton = {
                TextButton(onClick = { diskPrompt = null }) {
                    Text("知道了")
                }
            },
        )
    }
}

@Composable
private fun SquareIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    androidx.compose.material3.IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Icon(icon, contentDescription = description)
    }
}

@Composable
private fun TimelineMediaCard(
    media: UnifiedMedia,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(15.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            OptimizedThumbnail(
                model = media.thumbnailUrl,
                contentDescription = media.fileName,
                modifier = Modifier.fillMaxSize(),
            )
            if (media.mediaType == "video") {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.38f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "视频",
                        tint = Color.White,
                    )
                }
            }
            if (
                media.state == UnifiedMediaState.ARCHIVED_DISK_OFFLINE
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.18f)),
                )
            }
            MediaStatusBadge(
                state = media.state,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
            )
        }
    }
}

@Composable
private fun MediaStatusBadge(
    state: UnifiedMediaState,
    modifier: Modifier = Modifier,
) {
    val color = when (state) {
        UnifiedMediaState.LOCAL_ONLY -> Color(0xFF2E668A)
        UnifiedMediaState.BACKED_UP_MAC -> Color(0xFF2E7D4F)
        UnifiedMediaState.ARCHIVED_DISK_ONLINE -> Color(0xFF3D6A56)
        UnifiedMediaState.ARCHIVED_DISK_OFFLINE -> Color(0xFF636762)
    }
    val icon = when (state) {
        UnifiedMediaState.LOCAL_ONLY -> Icons.Rounded.Phone
        UnifiedMediaState.BACKED_UP_MAC -> Icons.Rounded.CheckCircle
        UnifiedMediaState.ARCHIVED_DISK_ONLINE,
        UnifiedMediaState.ARCHIVED_DISK_OFFLINE -> Icons.AutoMirrored.Rounded.List
    }
    Box(
        modifier = modifier
            .size(23.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.92f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = state.name,
            tint = color,
            modifier = Modifier.size(15.dp),
        )
    }
}

