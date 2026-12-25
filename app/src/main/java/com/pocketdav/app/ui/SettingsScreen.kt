package com.pocketdav.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pocketdav.app.BuildConfig
import com.pocketdav.app.data.AppSettings
import com.pocketdav.app.data.SettingsRepository

private const val LARGE_FILES_CMD =
    "Set-ItemProperty -Path HKLM:\\SYSTEM\\CurrentControlSet\\Services\\WebClient\\Parameters -Name FileSizeLimitInBytes -Value 0xFFFFFFFF; Restart-Service WebClient"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    locked: Boolean,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onPickFolder: () -> Unit,
    rootAccess: RootAccessState,
    onCheckRoot: () -> Unit,
    onToggleRootSmb: (Boolean) -> Unit,
) {
    Scaffold(topBar = { TopAppBar(title = { Text("设置") }) }) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (locked) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Info, null)
                            Spacer(Modifier.width(12.dp))
                            Text("请先关闭共享，再修改这些设置。", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            item {
                SectionCard("共享设置", Icons.Rounded.Folder) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !locked, onClick = onPickFolder)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("共享文件夹", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                prettyPath(settings.rootPath),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = onPickFolder, enabled = !locked) { Text("更改") }
                    }
                    Spacer(Modifier.height(8.dp))
                    SwitchRow(
                        "只读模式",
                        "电脑可以打开和复制文件，但不能修改或删除文件。",
                        settings.readOnly, !locked,
                    ) { v -> onUpdate { it.copy(readOnly = v) } }
                }
            }

            item {
                SectionCard("身份验证", Icons.Rounded.Lock) {
                    SwitchRow(
                        "启用密码验证",
                        "在共享 Wi-Fi 或公共 Wi-Fi 环境下建议开启。",
                        settings.requireAuth, !locked,
                    ) { v -> onUpdate { it.copy(requireAuth = v) } }
                    if (settings.requireAuth) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = settings.username,
                            onValueChange = { v -> onUpdate { it.copy(username = v.filterNot { c -> c.isWhitespace() || c == ':' }) } },
                            label = { Text("用户名") },
                            singleLine = true,
                            enabled = !locked,
                            isError = settings.username.isEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        var visible by rememberSaveable { mutableStateOf(false) }
                        OutlinedTextField(
                            value = settings.password,
                            onValueChange = { v -> onUpdate { it.copy(password = v.filterNot { c -> c.isWhitespace() }) } },
                            label = { Text("密码") },
                            singleLine = true,
                            enabled = !locked,
                            isError = settings.password.isEmpty(),
                            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                Row {
                                    IconButton(onClick = { visible = !visible }) {
                                        Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "显示密码")
                                    }
                                    IconButton(
                                        onClick = { onUpdate { it.copy(password = SettingsRepository.generatePassword()) }; visible = true },
                                        enabled = !locked,
                                    ) { Icon(Icons.Rounded.Refresh, "生成新密码") }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item {
                SectionCard("网络设置", Icons.Rounded.Lan) {
                    var portText by rememberSaveable(settings.port) { mutableStateOf(settings.port.toString()) }
                    val portValue = portText.toIntOrNull()
                    val portValid = portValue != null && portValue in 1024..65535
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { v ->
                            portText = v.filter(Char::isDigit).take(5)
                            portText.toIntOrNull()?.takeIf { it in 1024..65535 }?.let { p -> onUpdate { it.copy(port = p) } }
                        },
                        label = { Text("端口") },
                        supportingText = {
                            Text(
                                if (portValid) "默认端口：8080；若被占用会自动切换到可用端口，首页显示实际端口"
                                else "请输入 1024–65535 之间的数字",
                            )
                        },
                        isError = !portValid,
                        singleLine = true,
                        enabled = !locked,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    DriveLetterField("WebDAV 盘符（用于连接命令和脚本）", settings.driveLetter, !locked) { l -> onUpdate { it.copy(driveLetter = l) } }
                }
            }

            item {
                SectionCard("高速共享（SMB）", Icons.Rounded.Bolt) {
                    SwitchRow(
                        "同时启用 SMB 共享",
                        "非 Root 模式使用可配置的高端口；需要 Windows 11 24H2 或更高版本，并使用上方设置的用户名和密码。Root SMB 启用时，本模式暂不运行。",
                        settings.smbEnabled, !locked && !settings.rootSmbEnabled,
                    ) { v -> onUpdate { it.copy(smbEnabled = v) } }
                    if (settings.smbEnabled) {
                        Spacer(Modifier.height(12.dp))
                        var smbPortText by rememberSaveable(settings.smbPort) { mutableStateOf(settings.smbPort.toString()) }
                        val smbPortValid = smbPortText.toIntOrNull()?.let { it in 1024..65535 && it != settings.port } == true
                        OutlinedTextField(
                            value = smbPortText,
                            onValueChange = { v ->
                                smbPortText = v.filter(Char::isDigit).take(5)
                                smbPortText.toIntOrNull()?.takeIf { it in 1024..65535 && it != settings.port }
                                    ?.let { p -> onUpdate { it.copy(smbPort = p) } }
                            },
                            label = { Text("SMB 端口") },
                            supportingText = { Text(if (smbPortValid) "默认端口：4450" else "请输入 1024–65535 之间的数字，且不能与 WebDAV 端口相同") },
                            isError = !smbPortValid,
                            singleLine = true,
                            enabled = !locked && !settings.rootSmbEnabled,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        DriveLetterField("SMB 盘符（用于连接命令和脚本）", settings.smbDriveLetter, !locked && !settings.rootSmbEnabled) { l -> onUpdate { it.copy(smbDriveLetter = l) } }
                    }
                }
            }

            item {
                SectionCard("Root SMB（标准 445 端口）", Icons.Rounded.Bolt) {
                    SwitchRow(
                        "启用 Root SMB 共享",
                        "通过 Root 权限将标准 SMB TCP 445 转发到应用内部端口。开启后优先使用 Root SMB，地址显示为 IP/Phone:445。默认关闭。",
                        settings.rootSmbEnabled,
                        enabled = !locked && (rootAccess == RootAccessState.GRANTED || settings.rootSmbEnabled),
                        onChange = onToggleRootSmb,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when (rootAccess) {
                            RootAccessState.UNKNOWN -> "尚未检测 Root 权限。点击下方按钮后，Magisk 或 SuperSU 可能会弹出授权请求。"
                            RootAccessState.CHECKING -> "正在检测 Root 权限…"
                            RootAccessState.GRANTED -> "已取得 Root 授权，可以启用 Root SMB。"
                            RootAccessState.DENIED -> "未取得 Root 授权。请检查设备是否已 Root，以及 Magisk / SuperSU 是否允许 PocketDAV。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (rootAccess == RootAccessState.DENIED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onCheckRoot,
                            enabled = !locked && rootAccess != RootAccessState.CHECKING,
                        ) {
                            Text(if (rootAccess == RootAccessState.CHECKING) "正在检测…" else "检测并请求 Root 授权")
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("外部端口：TCP 445（固定）", style = MaterialTheme.typography.labelMedium)
                    }
                    if (settings.rootSmbEnabled) {
                        Text(
                            "Root SMB 启用后会替代普通高端口 SMB；内部监听端口自动分配，外部始终使用 445。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            item {
                SectionCard("Windows 使用说明", Icons.Rounded.TipsAndUpdates) {
                    Text("传输超过 50 MB 的文件", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Windows 默认将 WebDAV 文件大小限制为 50 MB。请以管理员身份打开 PowerShell，执行一次以下命令，将上限提升至 4 GB：",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    CopyField("PowerShell（管理员）", LARGE_FILES_CMD)
                    Spacer(Modifier.height(16.dp))
                    Text("视频打开很慢？", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "使用 WebDAV 盘符播放视频前，Windows 会先下载整个文件。建议改用高速共享（SMB），视频可以直接播放。未启用 SMB 时，请打开首页显示的浏览器地址并点击视频；也可以在 VLC 中选择“媒体 → 打开网络串流”，输入文件的网址。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("首次连接很慢？", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "在 Windows“设置 → 网络和 Internet → 代理”中，关闭“自动检测设置”。否则 Windows 每次连接前都会等待代理检测。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("“找不到网络路径”", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "请确认手机和电脑连接到同一网络，并确保 WebClient 服务正在运行。以管理员身份打开 PowerShell，执行“Start-Service WebClient”。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Text(
                    "PocketDAV · 版本 ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DriveLetterField(label: String, letter: String, enabled: Boolean, onPick: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = it }) {
        OutlinedTextField(
            value = "$letter:",
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ('D'..'Z').forEach { c ->
                DropdownMenuItem(text = { Text("$c:") }, onClick = { onPick(c.toString()); expanded = false })
            }
        }
    }
}
