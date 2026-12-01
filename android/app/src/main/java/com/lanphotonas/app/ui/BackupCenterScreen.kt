package com.lanphotonas.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lanphotonas.app.BackupUiState
import com.lanphotonas.app.UploadTaskProgress
import com.lanphotonas.app.upload.UploadTaskStatus
import com.lanphotonas.app.upload.UploadTaskUi
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BackupCenterScreen(
    state: BackupUiState,
    modifier: Modifier = Modifier,
    onStartOrPause: () -> Unit,
    onRetryAll: () -> Unit,
    onRetryTask: (UploadTaskUi) -> Unit,
    onSkipTask: (UploadTaskUi) -> Unit,
    onDeleteTask: (UploadTaskUi) -> Unit,
    onReleaseSpace: () -> Unit,
    onDismissLicensePrompt: () -> Unit,
) {
    val activeTasks by remember(state.tasks) {
        derivedStateOf {
            state.tasks.filter {
                it.status == UploadTaskStatus.UPLOADING ||
                    it.status == UploadTaskStatus.MERGING
            }
        }
    }
    val waitingTasks by remember(state.tasks) {
        derivedStateOf {
            state.tasks.filter {
                it.status == UploadTaskStatus.PENDING ||
                    it.status == UploadTaskStatus.FAILED ||
                    it.status == UploadTaskStatus.PAUSED
            }
        }
    }
    val completedTasks by remember(state.tasks) {
        derivedStateOf {
            state.tasks.filter { it.status == UploadTaskStatus.COMPLETED }
        }
    }
    var deleteCandidate by remember { mutableStateOf<UploadTaskUi?>(null) }
    val displayTotal = if (state.totalCount > 0) {
        state.totalCount
    } else {
        state.availablePendingCount
    }
    val displayCompleted = if (state.totalCount > 0) state.completedCount else 0
    val countProgress = if (displayTotal > 0) {
        (displayCompleted.toFloat() / displayTotal.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 18.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") {
            Column {
                Text(
                    "备份中心",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "三线程分片上传 · 断点恢复 · 唯一任务保护",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item(key = "dashboard") {
            BackupDashboard(
                state = state,
                displayCompleted = displayCompleted,
                displayTotal = displayTotal,
                countProgress = countProgress,
                onStartOrPause = onStartOrPause,
                onRetryAll = onRetryAll,
            )
        }

        item(key = "license-status") {
            LicenseStatusCard(
                status = state.licenseStatus,
                loading = state.licenseLoading,
                error = state.licenseError,
            )
        }

        item(key = "space-header") {
            ReleaseSpaceCard(state = state, onReleaseSpace = onReleaseSpace)
        }

        stickyHeader(key = "active-group") {
            GroupHeader(
                title = "正在上传",
                count = activeTasks.size,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (activeTasks.isEmpty()) {
            item(key = "active-empty") {
                EmptyGroupRow(
                    if (state.isPaused) "备份已暂停" else "当前没有正在传输的任务",
                )
            }
        } else {
            items(
                items = activeTasks,
                key = { it.taskId },
                contentType = { it.status },
            ) { task ->
                BackupTaskCard(
                    task = task,
                    progress = state.progressByTaskId[task.taskId],
                    canRetry = false,
                    onRetry = { onRetryTask(task) },
                    onSkip = { onSkipTask(task) },
                    onDelete = { deleteCandidate = task },
                )
            }
        }

        stickyHeader(key = "waiting-group") {
            GroupHeader(
                title = "等待与异常",
                count = waitingTasks.size,
                color = Color(0xFF9A6A2D),
            )
        }
        if (waitingTasks.isEmpty()) {
            item(key = "waiting-empty") {
                EmptyGroupRow("没有等待或失败任务")
            }
        } else {
            items(
                items = waitingTasks,
                key = { it.taskId },
                contentType = { it.status },
            ) { task ->
                BackupTaskCard(
                    task = task,
                    progress = state.progressByTaskId[task.taskId],
                    canRetry = !state.isUploadingRunning &&
                        task.status == UploadTaskStatus.FAILED,
                    onRetry = { onRetryTask(task) },
                    onSkip = { onSkipTask(task) },
                    onDelete = { deleteCandidate = task },
                )
            }
        }

        stickyHeader(key = "completed-group") {
            GroupHeader(
                title = "本轮已完成",
                count = completedTasks.size,
                color = Color(0xFF2E7D4F),
            )
        }
        if (completedTasks.isEmpty()) {
            item(key = "completed-empty") {
                EmptyGroupRow("完成文件会显示在这里")
            }
        } else {
            items(
                items = completedTasks,
                key = { it.taskId },
                contentType = { it.status },
            ) { task ->
                BackupTaskCard(
                    task = task,
                    progress = state.progressByTaskId[task.taskId],
                    canRetry = false,
                    onRetry = {},
                    onSkip = {},
                    onDelete = {},
                )
            }
        }
    }

    deleteCandidate?.let { task ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("永久删除媒体") },
            text = {
                Text(
                    "确定要从手机中永久删除 [${task.fileName}] 吗？此操作不可恢复",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteCandidate = null
                        onDeleteTask(task)
                    },
                ) {
                    Text("确定删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("取消")
                }
            },
        )
    }

    state.licensePromptMessage?.let { message ->
        AlertDialog(
            onDismissRequest = onDismissLicensePrompt,
            title = { Text("已暂停备份") },
            text = {
                Text(
                    message.ifBlank {
                        "电脑服务端已达免费试用 100 张上限，" +
                            "请在电脑端 Web 管理后台输入激活码解锁无限备份"
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = onDismissLicensePrompt) {
                    Text("知道了")
                }
            },
        )
    }
}

@Composable
private fun BackupDashboard(
    state: BackupUiState,
    displayCompleted: Int,
    displayTotal: Int,
    countProgress: Float,
    onStartOrPause: () -> Unit,
    onRetryAll: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF17201B),
        ),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (state.allComplete) "全部完成" else "已上传",
                        color = Color.White.copy(alpha = 0.58f),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "$displayCompleted",
                            color = Color.White,
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "/ $displayTotal",
                            color = Color.White.copy(alpha = 0.62f),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                }
                if (state.isUploadingRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(34.dp),
                        color = Color(0xFFB8E0C2),
                        strokeWidth = 3.dp,
                    )
                } else if (state.allComplete) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF8FD3A3),
                        modifier = Modifier.size(34.dp),
                    )
                }
            }

            LinearProgressIndicator(
                progress = { countProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = Color(0xFF9ED7AE),
                trackColor = Color.White.copy(alpha = 0.1f),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                DashboardMetric(
                    label = "实时速度",
                    value = formatSpeed(state.speedBytesPerSecond),
                )
                DashboardMetric(
                    label = "预计剩余",
                    value = formatEta(state),
                    alignEnd = true,
                )
            }

            Text(
                if (state.totalBytes > 0L) {
                    "${formatBytes(state.uploadedBytes)} / ${formatBytes(state.totalBytes)}"
                } else {
                    "等待开始备份"
                },
                color = Color.White.copy(alpha = 0.45f),
                style = MaterialTheme.typography.labelSmall,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onStartOrPause,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFBFE5C9),
                        contentColor = Color(0xFF193526),
                    ),
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                    )
                    Text(
                        when {
                            state.isUploadingRunning -> "暂停"
                            state.allComplete -> "开始新一轮"
                            state.tasks.isNotEmpty() -> "继续"
                            else -> "开始备份"
                        },
                    )
                }
                OutlinedButton(
                    onClick = onRetryAll,
                    enabled = !state.isUploadingRunning &&
                        (state.failedCount > 0 || state.pendingCount > 0),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Text("重试")
                }
            }
        }
    }
}

@Composable
private fun DashboardMetric(
    label: String,
    value: String,
    alignEnd: Boolean = false,
) {
    Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(
            label,
            color = Color.White.copy(alpha = 0.42f),
            style = MaterialTheme.typography.labelSmall,
        )
        Text(
            value,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun GroupHeader(
    title: String,
    count: Int,
    color: Color,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Row(
            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                count.toString(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun EmptyGroupRow(text: String) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun BackupTaskCard(
    task: UploadTaskUi,
    progress: UploadTaskProgress?,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onSkip: () -> Unit,
    onDelete: () -> Unit,
) {
    val progressPercent = progress?.progressPercent ?: 0
    val uploadedBytes = progress?.uploadedBytes ?: 0L
    val uploadedChunks = progress?.uploadedChunks ?: 0
    val errorMessage = progress?.errorMessage ?: task.errorMessage
    val statusColor = when (task.status) {
        UploadTaskStatus.UPLOADING,
        UploadTaskStatus.MERGING -> MaterialTheme.colorScheme.primary
        UploadTaskStatus.FAILED -> MaterialTheme.colorScheme.error
        UploadTaskStatus.COMPLETED -> Color(0xFF2E7D4F)
        UploadTaskStatus.PAUSED,
        UploadTaskStatus.PENDING -> Color(0xFF9A6A2D)
    }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                ) {
                    Text(
                        task.fileName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        statusLabel(task.status),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                    )
                }
                Text(
                    "$progressPercent%",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            LinearProgressIndicator(
                progress = { progressPercent / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape),
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${formatBytes(uploadedBytes)} / ${formatBytes(task.totalBytes)}" +
                        if (task.totalChunks > 0) {
                            " · $uploadedChunks/${task.totalChunks} 分片"
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (
                    task.status == UploadTaskStatus.FAILED ||
                    task.status == UploadTaskStatus.PENDING
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (canRetry) {
                            TextButton(onClick = onRetry) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text("重试")
                            }
                        }
                        TextButton(onClick = onSkip) {
                            Text("跳过")
                        }
                        TextButton(onClick = onDelete) {
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ReleaseSpaceCard(
    state: BackupUiState,
    onReleaseSpace: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFFE7F1E9),
        ),
        shape = RoundedCornerShape(22.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Rounded.Delete,
                contentDescription = null,
                tint = Color(0xFF285B3C),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    "可安全释放 ${formatBytes(state.releaseBytes)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "${state.releaseCount} 个文件已确认备份",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(
                onClick = onReleaseSpace,
                enabled = state.releaseCount > 0,
            ) {
                Text("释放空间")
            }
        }
    }
}

private fun statusLabel(status: UploadTaskStatus): String = when (status) {
    UploadTaskStatus.PENDING -> "等待上传"
    UploadTaskStatus.UPLOADING -> "正在上传"
    UploadTaskStatus.MERGING -> "服务端合并校验"
    UploadTaskStatus.FAILED -> "上传失败"
    UploadTaskStatus.COMPLETED -> "已完成"
    UploadTaskStatus.PAUSED -> "已暂停"
}

private fun formatSpeed(bytesPerSecond: Double): String {
    if (bytesPerSecond <= 0.0) return "0.0 MB/s"
    return String.format(
        Locale.US,
        "%.1f MB/s",
        bytesPerSecond / (1024.0 * 1024.0),
    )
}

private fun formatEta(state: BackupUiState): String {
    if (state.allComplete) return "已完成"
    val seconds = state.etaSeconds ?: return "计算中..."
    if (seconds <= 0) return "即将完成"
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainingSeconds = seconds % 60
    return when {
        hours > 0 -> "约 $hours 小时 $minutes 分"
        minutes > 0 -> "约 $minutes 分 $remainingSeconds 秒"
        else -> "约 $remainingSeconds 秒"
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit += 1
    }
    return if (value >= 100 || unit == 0) {
        String.format(Locale.US, "%.0f %s", value, units[unit])
    } else {
        String.format(Locale.US, "%.1f %s", value, units[unit])
    }
}

