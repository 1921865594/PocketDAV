package com.pocketdav.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdav.app.server.RequestEvent
import java.text.DateFormat
import java.util.Date

private val FILE_METHODS = setOf("GET", "PUT", "DELETE", "MKCOL", "MOVE", "COPY")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityScreen(log: List<RequestEvent>, onClear: () -> Unit) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val items = remember(log, showAll) {
        if (showAll) log
        else log.filter { it.method in FILE_METHODS && !(it.method == "GET" && it.path.endsWith("/")) && it.status != 401 &&
                // Windows creates an empty placeholder before uploading the real content.
                !(it.method == "PUT" && it.bytesIn == 0L) }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("活动记录") },
                actions = {
                    IconButton(onClick = onClear, enabled = log.isNotEmpty()) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "清空活动记录")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding())) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showAll, onClick = { showAll = false }, label = { Text("文件操作") })
                FilterChip(selected = showAll, onClick = { showAll = true }, label = { Text("全部请求") })
            }
            if (items.isEmpty()) {
                EmptyState(showAll)
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items, key = { it.id }) { EventRow(it) }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(showAll: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            IconBadge(
                Icons.Rounded.History,
                container = MaterialTheme.colorScheme.surfaceContainerHigh,
                content = MaterialTheme.colorScheme.onSurfaceVariant,
                size = 72,
            )
            Spacer(Modifier.height(16.dp))
            Text("暂无记录", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                if (showAll) "电脑发起的请求会显示在这里。" else "电脑打开、保存、移动或删除的文件会显示在这里。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private data class EventStyle(val icon: ImageVector, val verb: String)

private fun styleFor(e: RequestEvent): EventStyle = when (e.method) {
    "GET" -> EventStyle(Icons.Rounded.CloudDownload, "电脑读取")
    "PUT" -> EventStyle(Icons.Rounded.CloudUpload, "电脑写入")
    "DELETE" -> EventStyle(Icons.Rounded.Delete, "已删除")
    "MKCOL" -> EventStyle(Icons.Rounded.CreateNewFolder, "已创建文件夹")
    "MOVE" -> EventStyle(Icons.AutoMirrored.Rounded.DriveFileMove, "已移动/重命名")
    "COPY" -> EventStyle(Icons.Rounded.ContentCopy, "已复制")
    "PROPFIND" -> EventStyle(Icons.Rounded.FolderOpen, "已浏览")
    "PROPPATCH" -> EventStyle(Icons.Rounded.Edit, "已更新属性")
    "LOCK", "UNLOCK" -> EventStyle(Icons.Rounded.Lock, if (e.method == "LOCK") "已锁定" else "已解锁")
    else -> EventStyle(Icons.Rounded.Search, e.method)
}

@Composable
private fun EventRow(e: RequestEvent) {
    val style = styleFor(e)
    val failed = e.status >= 400
    val name = e.path.trimEnd('/').substringAfterLast('/').ifEmpty { "/" }
    val parent = e.path.trimEnd('/').substringBeforeLast('/', "").ifEmpty { "/" }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                style.icon,
                container = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                content = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                size = 40,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(style.verb)
                        val bytes = e.bytesIn + e.bytesOut
                        if (bytes > 0) append(" · ").append(formatBytes(bytes))
                        append(" · ").append(parent)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(e.time)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (failed) {
                    Text(
                        "错误 ${e.status}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    Text(e.client, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
