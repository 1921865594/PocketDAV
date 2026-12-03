package com.pocketdav.app.ui

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pocketdav.app.data.AppSettings
import com.pocketdav.app.data.ServerInfo
import com.pocketdav.app.data.ServerStatus
import com.pocketdav.app.data.TransferStats
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    info: ServerInfo,
    settings: AppSettings,
    stats: TransferStats,
    storageGranted: Boolean,
    onToggle: () -> Unit,
    onGrantStorage: () -> Unit,
    onPickFolder: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Pocket", fontWeight = FontWeight.Bold)
                    Text("DAV", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            })
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp, bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!storageGranted) item { PermissionCard(onGrantStorage) }
            item { StatusCard(info, settings, onToggle) }
            if (info.status == ServerStatus.ERROR && info.error != null) {
                item { ErrorCard(info.error) }
            }
            if (info.status == ServerStatus.RUNNING) {
                item { StatsRow(info, stats) }
                item { ConnectCard(info, settings) }
            } else {
                item { ShareSummaryCard(settings, onPickFolder, onOpenSettings) }
            }
        }
    }
}

@Composable
private fun StatusCard(info: ServerInfo, settings: AppSettings, onToggle: () -> Unit) {
    val running = info.status == ServerStatus.RUNNING
    val starting = info.status == ServerStatus.STARTING
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (running) scheme.primaryContainer else scheme.surfaceContainerHigh, label = "c")
    val buttonColor by animateColorAsState(if (running) scheme.primary else scheme.surfaceContainerHighest, label = "b")
    val iconColor by animateColorAsState(if (running) scheme.onPrimary else scheme.onSurfaceVariant, label = "i")
    val onContainer = if (running) scheme.onPrimaryContainer else scheme.onSurface

    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 28.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(168.dp)) {
                if (running || starting) {
                    val pulse = rememberInfiniteTransition(label = "pulse")
                    val s by pulse.animateFloat(
                        0.75f, 1.05f,
                        infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "s",
                    )
                    val a by pulse.animateFloat(
                        0.45f, 0f,
                        infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "a",
                    )
                    Box(
                        Modifier
                            .size(168.dp)
                            .scale(s)
                            .graphicsLayer { alpha = a }
                            .clip(CircleShape)
                            .background(scheme.primary),
                    )
                }
                Surface(
                    onClick = onToggle,
                    shape = CircleShape,
                    color = buttonColor,
                    shadowElevation = if (running) 8.dp else 2.dp,
                    modifier = Modifier.size(120.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (running) "停止服务" else "启动服务",
                            tint = iconColor,
                            modifier = Modifier.size(56.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                when (info.status) {
                    ServerStatus.RUNNING -> "共享已开启"
                    ServerStatus.STARTING -> "正在启动…"
                    else -> "共享已关闭"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = onContainer,
            )
            Spacer(Modifier.height(4.dp))
            val folderName = File(settings.rootPath).name.ifEmpty { "存储空间" }
            Text(
                if (running) "电脑现在可以访问“${prettyPath(info.rootPath).substringAfterLast('/')}”"
                else "点击按钮，将“${prettyPath(settings.rootPath).substringAfterLast('/').ifEmpty { folderName }}”共享给电脑",
                style = MaterialTheme.typography.bodyMedium,
                color = onContainer.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StatsRow(info: ServerInfo, stats: TransferStats) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(info.startedAt) {
        while (true) {
            now = System.currentTimeMillis(); delay(1000)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("运行时长", formatDuration(now - info.startedAt), Icons.Rounded.Timer, Modifier.weight(1f))
        StatTile("发送到电脑", formatBytes(stats.bytesOut), Icons.Rounded.North, Modifier.weight(1f))
        StatTile("来自电脑", formatBytes(stats.bytesIn), Icons.Rounded.South, Modifier.weight(1f))
        StatTile("设备数量", stats.clients.size.toString(), Icons.Rounded.Devices, Modifier.weight(1f))
    }
}

@Composable
private fun ConnectCard(info: ServerInfo, settings: AppSettings) {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableStateOf(0) }
    val addresses = info.addresses
    if (addresses.isEmpty()) {
        SectionCard("Windows 连接方式", Icons.Rounded.Computer) {
            Text(
                "未检测到可用网络。请将手机和电脑连接到同一 Wi-Fi，或开启手机热点并让电脑接入。",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }
    val address = addresses[selected.coerceIn(0, addresses.lastIndex)]
    val uncPath = "\\\\${address.ip}@${info.port}\\DavWWWRoot"
    val url = "http://${address.ip}:${info.port}/"
    val netUse = buildString {
        append("net use ${settings.driveLetter}: $uncPath")
        if (info.requireAuth) append(" /user:${settings.username} ${settings.password}")
        append(" /persistent:yes")
    }
    var showSteps by rememberSaveable { mutableStateOf(true) }

    SectionCard(
        "Windows 连接方式",
        Icons.Rounded.Computer,
        trailing = {
            IconButton(onClick = {
                val text = buildString {
                    append("PocketDAV 地址：$uncPath\n浏览器地址：$url")
                    if (info.requireAuth) append("\n用户名：${settings.username}")
                }
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                        "分享连接地址",
                    ),
                )
            }) { Icon(Icons.Rounded.Share, contentDescription = "分享连接地址") }
        },
    ) {
        if (addresses.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                addresses.forEachIndexed { i, a ->
                    FilterChip(
                        selected = i == selected,
                        onClick = { selected = i },
                        label = { Text(a.label) },
                        leadingIcon = { Icon(Icons.Rounded.Lan, null, Modifier.size(18.dp)) },
                    )
                }
            }
        }
        if (info.rootSmbActive) {
            val rootAddress = "${address.ip}/Phone:445"
            val rootUnc = "\\\\${address.ip}\\Phone"
            val rootCommand = "net use ${settings.smbDriveLetter}: \"$rootUnc\" /user:${settings.username} ${settings.password} /persistent:yes"
            Text("Root SMB（标准 TCP 445）", style = MaterialTheme.typography.titleSmall)
            Text(
                "已通过 Root 将标准 SMB 端口 445 转发到应用内部端口。Windows 可直接使用，无需 /TCPPORT 参数。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
            CopyField("Root SMB 地址", rootAddress, emphasize = true)
            Spacer(Modifier.height(8.dp))
            CopyField("Windows 映射命令", rootCommand)
            Spacer(Modifier.height(16.dp))
            Text("标准共享（WebDAV）", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
        } else if (info.smbPort > 0) {
            val smbCmd = "net use ${settings.smbDriveLetter}: \\\\${address.ip}\\${com.pocketdav.app.smb.SmbConfig.DEFAULT_SHARE}" +
                " /TCPPORT:${info.smbPort} /user:${settings.username} ${settings.password} /persistent:yes"
            Text("高速共享（SMB）", style = MaterialTheme.typography.titleSmall)
            Text(
                "适合播放视频和传输大文件，可直接播放且没有文件大小限制。需要 Windows 11 24H2 或更高版本。\n请将以下命令粘贴到 PowerShell 或命令提示符中执行：",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
            CopyField("连接盘符 ${settings.smbDriveLetter}: 的命令", smbCmd, emphasize = true)
            Spacer(Modifier.height(16.dp))
            Text("标准共享（WebDAV）", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
        } else if (info.smbError != null) {
            val label = if (settings.rootSmbEnabled) "Root SMB" else "高速共享（SMB）"
            Text(
                "$label 未启用：${info.smbError}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        if (info.smbPort > 0 && info.smbError != null) {
            Text(
                info.smbError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        CopyField("文件资源管理器地址", uncPath, emphasize = info.smbPort == 0 && !info.rootSmbActive)
        Spacer(Modifier.height(8.dp))
        CopyField("浏览器访问地址", url)
        Row(Modifier.padding(start = 4.dp, top = 6.dp), verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Rounded.PlayCircle, null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp).padding(top = 1.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "播放视频时，建议打开浏览器访问地址，视频可以立即开始播放。使用 WebDAV 盘符时，Windows 会先下载整个文件。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (info.requireAuth) {
            Spacer(Modifier.height(8.dp))
            CredentialsRow(settings)
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { showSteps = !showSteps }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "在文件资源管理器中映射为网络驱动器",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Icon(if (showSteps) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
        }
        AnimatedVisibility(showSteps, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column {
                StepRow(1, "在电脑上打开文件资源管理器，点击“此电脑”。")
                StepRow(2, "点击工具栏中的“⋯（查看更多）”，再选择“映射网络驱动器”。")
                StepRow(3, "选择一个盘符，并将文件资源管理器地址粘贴到“文件夹”输入框中。")
                if (info.requireAuth) {
                    StepRow(4, "点击“完成”。Windows 提示登录时，输入上方的用户名和密码，并勾选“记住我的凭据”。")
                } else {
                    StepRow(4, "点击“完成”，手机共享目录就会显示在“此电脑”中。")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "提示：共享目录中包含“${com.pocketdav.app.service.WindowsTools.FOLDER}”工具文件夹，里面提供快捷脚本，可在电脑上双击连接网络驱动器或解除 50 MB 限制。关闭共享后，该文件夹会自动移除。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "仅浏览文件？也可以直接将地址粘贴到文件资源管理器的地址栏中。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    Icon(Icons.Rounded.Terminal, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("或者在 PowerShell / 命令提示符中执行", style = MaterialTheme.typography.labelLarge)
                }
                CopyField("命令", netUse)
            }
        }
    }
}

@Composable
private fun CredentialsRow(settings: AppSettings) {
    var visible by rememberSaveable { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Key, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("登录用户", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text(
                    settings.username,
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    if (visible) settings.password else "•".repeat(settings.password.length.coerceAtMost(12)),
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "隐藏密码" else "显示密码",
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@Composable
private fun ShareSummaryCard(settings: AppSettings, onPickFolder: () -> Unit, onOpenSettings: () -> Unit) {
    SectionCard("共享内容", Icons.Rounded.FolderOpen) {
        SummaryRow(Icons.Rounded.Folder, "文件夹", prettyPath(settings.rootPath), onPickFolder, "更改")
        SummaryRow(
            if (settings.requireAuth) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            "身份验证",
            if (settings.requireAuth) "需要密码（用户“${settings.username}”）" else "同一网络中的任何人均可连接",
            onOpenSettings, "修改",
        )
        SummaryRow(
            Icons.Rounded.Lan, "访问权限",
            (if (settings.readOnly) "只读" else "读写") + " · 端口 ${settings.port}",
            onOpenSettings, "修改",
        )
    }
}

@Composable
private fun SummaryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
    action: String,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        TextButton(onClick = onClick) { Text(action) }
    }
}

@Composable
private fun PermissionCard(onGrant: () -> Unit) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Spacer(Modifier.width(12.dp))
                Text(
                    "授予文件访问权限",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "PocketDAV 需要“所有文件访问权限”，电脑才能查看和管理手机中的文件。文件始终保留在本地网络内，不会上传到互联网。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onGrant) { Text("授权访问") }
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(Modifier.padding(20.dp)) {
            Icon(
                if (message.contains("port", true)) Icons.Rounded.Warning else Icons.Rounded.ErrorOutline,
                null, tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    "无法启动共享",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}
