package com.lanphotonas.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.lanphotonas.app.network.MediaFolderDto
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun FolderListScreen(
    baseUrl: String,
    folders: List<MediaFolderDto>,
    loading: Boolean,
    error: String,
    modifier: Modifier = Modifier,
    onOpenFolder: (MediaFolderDto) -> Unit,
    onCreateRule: (
        folderName: String,
        startDate: String,
        endDate: String,
        applyImmediately: Boolean,
    ) -> Unit,
) {
    var showCreateRule by remember { mutableStateOf(false) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "归档文件夹",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "${folders.size} 个事件或月份目录",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedButton(onClick = { showCreateRule = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text("新建归档")
                }
            }
        }
        if (error.isNotBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
        if (loading && folders.isEmpty()) {
            items(8) {
                Box(
                    Modifier
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        } else if (folders.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 84.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("尚无归档文件夹")
                    Text(
                        "上传媒体或创建日期事件规则后会显示在这里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(folders, key = { it.folderName }) { folder ->
                FolderCard(
                    folder = folder,
                    baseUrl = baseUrl,
                    onClick = { onOpenFolder(folder) },
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showCreateRule) {
        CreateRuleDialog(
            onDismiss = { showCreateRule = false },
            onSubmit = { name, start, end, apply ->
                showCreateRule = false
                onCreateRule(name, start, end, apply)
            },
        )
    }
}

@Composable
private fun FolderCard(
    folder: MediaFolderDto,
    baseUrl: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            OptimizedThumbnail(
                model = absoluteFolderCoverUrl(baseUrl, folder.coverThumbUrl),
                contentDescription = folder.folderName,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.48f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    "${folder.mediaCount} 项",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.9f))
                    .padding(5.dp),
            ) {
                Icon(
                    when (folder.storageLocation) {
                        "mac_local" -> Icons.Rounded.CheckCircle
                        "external_disk" -> Icons.AutoMirrored.Rounded.List
                        else -> Icons.Rounded.Phone
                    },
                    contentDescription = folder.storageLocation,
                    modifier = Modifier.size(15.dp),
                    tint = Color(0xFF315F45),
                )
            }
        }
        Column(Modifier.padding(12.dp)) {
            Text(
                folder.folderName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "${formatBytes(folder.totalSize)} · ${storageLabel(folder)}",
                maxLines = 1,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CreateRuleDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, Boolean) -> Unit,
) {
    val today = remember { LocalDate.now() }
    var folderName by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf(today.toString()) }
    var endDate by remember { mutableStateOf(today.toString()) }
    var applyImmediately by remember { mutableStateOf(true) }
    var validationError by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("创建日期事件归档") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("文件夹名，如 20261120-北京旅游") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = startDate,
                    onValueChange = { startDate = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("开始日期 YYYY-MM-DD") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = endDate,
                    onValueChange = { endDate = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("结束日期 YYYY-MM-DD") },
                    singleLine = true,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Switch(
                        checked = applyImmediately,
                        onCheckedChange = { applyImmediately = it },
                    )
                    Text(
                        "立即整理已入库照片",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                TextButton(
                    onClick = {
                        val date = runCatching {
                            LocalDate.parse(startDate)
                        }.getOrNull()
                        if (date != null) {
                            folderName = date.format(
                                DateTimeFormatter.ofPattern("yyyyMMdd"),
                            ) + "-旅行"
                        }
                    },
                ) {
                    Text("按开始日期生成名称")
                }
                if (validationError.isNotBlank()) {
                    Text(
                        validationError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    validationError = when {
                        folderName.isBlank() -> "请输入文件夹名称"
                        runCatching { LocalDate.parse(startDate) }.isFailure ->
                            "开始日期格式无效"
                        runCatching { LocalDate.parse(endDate) }.isFailure ->
                            "结束日期格式无效"
                        LocalDate.parse(endDate) < LocalDate.parse(startDate) ->
                            "结束日期不能早于开始日期"
                        !folderName.startsWith(startDate.replace("-", "")) ->
                            "文件夹名必须以开始日期开头"
                        else -> {
                            onSubmit(folderName, startDate, endDate, applyImmediately)
                            ""
                        }
                    }
                },
            ) {
                Text("创建规则")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun absoluteFolderCoverUrl(baseUrl: String, path: String): String {
    if (path.startsWith("http://") || path.startsWith("https://")) return path
    return "${baseUrl.trimEnd('/')}/${path.trimStart('/')}"
}

private fun storageLabel(folder: MediaFolderDto): String = when (folder.storageLocation) {
    "mac_local" -> "Mac"
    "external_disk" -> "移动硬盘"
    else -> "混合存储"
}

