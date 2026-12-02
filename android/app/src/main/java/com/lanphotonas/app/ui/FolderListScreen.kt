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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import com.lanphotonas.app.i18n.LocalAppStrings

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
    val strings = LocalAppStrings.current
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
            strings["nav.folders"],
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
            strings.format("gallery.folderCount", "count" to folders.size),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedButton(onClick = { showCreateRule = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
            Text(strings["rules.create"])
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
            Text(strings["gallery.noFolders"])
                    Text(
            strings["gallery.noFoldersHint"],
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
        CreateArchiveRuleDialog(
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
    val strings = LocalAppStrings.current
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
                    strings.format("gallery.itemCount", "count" to folder.mediaCount),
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
                "${formatBytes(folder.totalSize)} · ${storageLabel(folder, strings)}",
                maxLines = 1,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun absoluteFolderCoverUrl(baseUrl: String, path: String): String {
    if (path.startsWith("http://") || path.startsWith("https://")) return path
    return "${baseUrl.trimEnd('/')}/${path.trimStart('/')}"
}

private fun storageLabel(
    folder: MediaFolderDto,
    strings: com.lanphotonas.app.i18n.AppStrings,
): String = when (folder.storageLocation) {
    "mac_local" -> strings["viewer.localComputer"]
    "external_disk" -> strings["viewer.mobileDisk"]
    else -> strings["gallery.mixed"]
}

