package com.pocketdav.app.ui

import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.util.Locale

private data class QuickPlace(val label: String, val icon: ImageVector, val dir: File)

@Composable
fun FolderPickerDialog(initialPath: String, onDismiss: () -> Unit, onPicked: (String) -> Unit) {
    val storageRoot = remember { Environment.getExternalStorageDirectory() }
    val places = remember {
        listOf(
            QuickPlace("手机存储", Icons.Rounded.PhoneAndroid, storageRoot),
            QuickPlace("下载", Icons.Rounded.Download, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)),
            QuickPlace("相机", Icons.Rounded.PhotoCamera, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)),
            QuickPlace("图片", Icons.Rounded.Image, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)),
            QuickPlace("文档", Icons.Rounded.Description, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)),
            QuickPlace("视频", Icons.Rounded.Movie, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)),
            QuickPlace("音乐", Icons.Rounded.MusicNote, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)),
        ).filter { it.dir.isDirectory }
    }
    var current by remember {
        mutableStateOf(File(initialPath).takeIf { it.isDirectory } ?: storageRoot)
    }
    var refresh by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    val children = remember(current, refresh) {
        current.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedWith(compareBy({ it.name.startsWith(".") }, { it.name.lowercase(Locale.ROOT) }))
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp),
        ) {
            Column(Modifier.padding(top = 24.dp, bottom = 12.dp)) {
                Text(
                    "选择要共享的文件夹",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    places.forEach { p ->
                        AssistChip(
                            onClick = { current = p.dir },
                            label = { Text(p.label) },
                            leadingIcon = { Icon(p.icon, null, Modifier.size(18.dp)) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val parent = current.parentFile
                    val canGoUp = parent != null && current.absolutePath != storageRoot.absolutePath && parent.canRead()
                    IconButton(onClick = { parent?.let { current = it } }, enabled = canGoUp) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回上一级")
                    }
                    Text(
                        prettyPath(current.absolutePath),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { creating = true }) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "新建文件夹")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .heightIn(min = 200.dp),
                ) {
                    when {
                        children == null -> Message("无法读取此文件夹，请确认已授予“所有文件访问权限”。")
                        children.isEmpty() -> Message("此文件夹中没有子文件夹，可以直接共享当前文件夹。")
                        else -> LazyColumn(Modifier.fillMaxWidth()) {
                            items(children, key = { it.absolutePath }) { dir ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { current = dir }
                                        .padding(horizontal = 24.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Rounded.Folder, null,
                                        tint = if (dir.name.startsWith(".")) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(16.dp))
                                    Text(dir.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onPicked(current.absolutePath) }) {
                        Text("共享“${current.name.ifEmpty { "存储空间" }.let { if (current == storageRoot) "手机存储" else it }}”", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (creating) {
        var name by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { creating = false },
            icon = { Icon(Icons.Rounded.CreateNewFolder, null) },
            title = { Text("新建文件夹") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("文件夹名称") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = name.trim()
                    when {
                        clean.isEmpty() || clean.contains('/') || clean == "." || clean == ".." -> error = "请输入有效的文件夹名称"
                        File(current, clean).exists() -> error = "该文件夹名称已存在"
                        File(current, clean).mkdir() -> {
                            current = File(current, clean); refresh++; creating = false
                        }
                        else -> error = "创建文件夹失败"
                    }
                }) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
