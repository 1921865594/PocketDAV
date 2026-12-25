package com.pocketdav.app.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network as AndroidNetwork
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.pocketdav.app.MainActivity
import com.pocketdav.app.R
import com.pocketdav.app.data.Network
import com.pocketdav.app.data.ServerState
import com.pocketdav.app.data.ServerStatus
import com.pocketdav.app.data.SettingsRepository
import com.pocketdav.app.data.AppSettings
import com.pocketdav.app.server.DavServer
import com.pocketdav.app.server.RequestEvent
import com.pocketdav.app.smb.SmbConfig
import com.pocketdav.app.smb.SmbEvent
import com.pocketdav.app.smb.SmbServer
import com.pocketdav.app.server.ServerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

class DavService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: DavServer? = null
    private var smb: SmbServer? = null
    @Volatile private var rootSmb: SmbServer? = null
    @Volatile private var rootSmbForwardingInstalled = false
    @Volatile private var active: AppSettings? = null
    private var toolsRoot: File? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverything()
                return START_NOT_STICKY
            }
            else -> if (server == null) startServer()
        }
        return START_STICKY
    }

    private fun startServer() {
        val settings = SettingsRepository.get(this).current
        ServerState.setInfo {
            it.copy(status = ServerStatus.STARTING, error = null, port = settings.port, rootPath = settings.rootPath, smbPort = 0, smbError = null, rootSmbActive = false)
        }
        startInForeground(buildNotification("正在启动…"))

        scope.launch {
            try {
                val root = File(settings.rootPath)
                if (!root.isDirectory) error("找不到共享文件夹：\n${settings.rootPath}")
                val staleRootRuleError = cleanupStaleRootSmbRule()
                val config = ServerConfig(
                    port = settings.port,
                    root = root,
                    readOnly = settings.readOnly,
                    requireAuth = settings.requireAuth,
                    username = settings.username,
                    password = settings.password,
                    reservedPorts = if (settings.smbEnabled && !settings.rootSmbEnabled) setOf(settings.smbPort) else emptySet(),
                )
                val s = DavServer(config) { ServerState.record(it) }
                s.start()
                server = s
                if (s.boundPort != settings.port) {
                    android.util.Log.w(
                        "PocketDAV-Server",
                        "WebDAV port ${settings.port} is unavailable; using ${s.boundPort} instead.",
                    )
                }
                active = settings.copy(port = s.boundPort)
                toolsRoot = root
                val smbError = startSmb(settings, root) ?: staleRootRuleError.takeUnless { rootSmb != null }
                acquireLocks()
                watchNetwork()
                ServerState.resetStats()
                val addresses = Network.localAddresses()
                ServerState.setInfo {
                    it.copy(
                        status = ServerStatus.RUNNING,
                        port = s.boundPort,
                        addresses = addresses,
                        startedAt = System.currentTimeMillis(),
                        requireAuth = settings.requireAuth,
                        readOnly = settings.readOnly,
                        smbPort = when { rootSmb != null -> RootSmbForwarder.EXTERNAL_PORT; smb != null -> settings.smbPort; else -> 0 },
                        smbError = smbError,
                        rootSmbActive = rootSmb != null && rootSmbForwardingInstalled,
                        username = settings.username,
                    )
                }
                writeTools(addresses.firstOrNull()?.ip)
                updateNotification()
            } catch (e: Throwable) {
                // Keep the full exception in Logcat; release/R8 stack traces are
                // essential when diagnosing engine or reflective startup failures.
                android.util.Log.e("PocketDAV-Server", "共享服务启动失败", e)
                ServerState.setInfo {
                    it.copy(
                        status = ServerStatus.ERROR,
                        error = "${e.javaClass.simpleName}: ${e.message ?: e.toString()}",
                    )
                }
                stopEverything(keepError = true)
            }
        }
    }

    private fun stopEverything(keepError: Boolean = false) {
        val stoppingServer = server
        server = null
        releaseLocks()
        networkCallback?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        networkCallback = null
        if (!keepError) ServerState.setInfo {
            it.copy(status = ServerStatus.STOPPED, error = null, addresses = emptyList(), smbPort = 0, smbError = null, rootSmbActive = false)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Root shell cleanup must not block the service's main thread.
        scope.launch {
            stoppingServer?.let { runCatching { it.stop() } }
            stopSmbAndTools()
            stopSelf()
        }
    }

    override fun onDestroy() {
        server?.let { runCatching { it.stop() } }
        server = null
        stopSmbAndTools()
        releaseLocks()
        if (ServerState.info.value.status != ServerStatus.ERROR) {
            ServerState.setInfo { it.copy(status = ServerStatus.STOPPED, addresses = emptyList(), smbPort = 0, smbError = null, rootSmbActive = false) }
        }
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------ keep alive

    @SuppressLint("WakelockTimeout")
    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PocketDAV::server")
            .apply { setReferenceCounted(false); acquire() }
        val wifiMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = applicationContext.getSystemService(WifiManager::class.java)
            ?.createWifiLock(wifiMode, "PocketDAV::wifi")
            ?.apply { setReferenceCounted(false); acquire() }
    }

    private fun releaseLocks() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wifiLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        wifiLock = null
    }

    private fun watchNetwork() {
        val cm = getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: AndroidNetwork) = refreshAddresses()
            override fun onLost(network: AndroidNetwork) = refreshAddresses()
            override fun onLinkPropertiesChanged(network: AndroidNetwork, lp: android.net.LinkProperties) = refreshAddresses()
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }.onSuccess { networkCallback = cb }
    }

    private fun refreshAddresses() {
        if (server == null) return
        val addresses = Network.localAddresses()
        ServerState.setInfo { it.copy(addresses = addresses) }
        updateNotification()
        scope.launch {
            // Android/netd may rebuild firewall chains when Wi-Fi or the active network changes.
            // Rebuild the per-address TCP/445 DNAT and translated-port INPUT rules atomically.
            val rootServer = rootSmb
            if (rootServer != null && active?.rootSmbEnabled == true) {
                val localIps = addresses.map { it.ip }
                // Mark before changing rules: a partial iptables failure must still be cleaned up.
                markRootSmbRuleInstalled(true)
                val (result, probe) = if (rootServer.isListening) {
                    RootSmbForwarder.installAndProbe(rootServer.boundPort, localIps)
                } else {
                    val failed = RootSmbForwarder.CommandResult(false, "SMB 内部监听套接字已关闭。")
                    failed to failed
                }
                android.util.Log.i("PocketDAV-RootSMB", "network rebind: ${result.output}")
                android.util.Log.i("PocketDAV-RootSMB", "network probe: ${probe.output}")
                rootSmbForwardingInstalled = result.success && probe.success
                if (rootSmbForwardingInstalled) {
                    markRootSmbRuleInstalled(true)
                    ServerState.setInfo {
                        it.copy(smbError = null, rootSmbActive = true, smbPort = RootSmbForwarder.EXTERNAL_PORT)
                    }
                } else {
                    val cleanup = RootSmbForwarder.remove()
                    if (cleanup.success) markRootSmbRuleInstalled(false)
                    ServerState.setInfo {
                        it.copy(
                            smbError = "网络变化后 Root SMB 445 未通过检查：${if (!result.success) result.output else probe.output}",
                            rootSmbActive = false,
                            smbPort = 0,
                        )
                    }
                }
            }
            writeTools(addresses.firstOrNull()?.ip)
        }
    }

    // ------------------------------------------------------------ SMB + helper files

    /** Starts the SMB server if enabled. Returns an error text, or null. WebDAV keeps running either way. */
    private fun startSmb(settings: AppSettings, root: File): String? {
        if (settings.rootSmbEnabled) return startRootSmb(settings, root)
        if (!settings.smbEnabled) return null
        if (settings.username.isBlank() || settings.password.isBlank()) return "SMB 共享需要用户名和密码，请前往设置页面填写。"
        return try {
            val s = SmbServer(
                SmbConfig(settings.smbPort, root, settings.readOnly, settings.username, settings.password),
            ) { e -> ServerState.record(e.toRequestEvent()) }
            s.start()
            smb = s
            null
        } catch (e: Throwable) {
            e.message ?: e.toString()
        }
    }

    /** Root mode keeps the SMB implementation in-app and redirects external TCP/445 to it. */
    private fun startRootSmb(settings: AppSettings, root: File): String? {
        if (settings.username.isBlank() || settings.password.isBlank()) {
            return "Root SMB 需要有效的用户名和密码，请前往设置页面填写。"
        }
        var started: SmbServer? = null
        return try {
            val s = SmbServer(
                SmbConfig(0, root, settings.readOnly, settings.username, settings.password),
            ) { e -> ServerState.record(e.toRequestEvent()) }
            s.start()
            started = s
            if (!s.isListening) {
                s.stop()
                return "Root SMB 内部监听启动失败，未创建 445 转发。"
            }
            val localIps = Network.localAddresses().map { it.ip }
            if (localIps.isEmpty()) {
                s.stop()
                return "没有检测到可供其他设备访问的局域网 IPv4 地址。请先连接 Wi-Fi 或开启手机热点。"
            }
            // Mark before installation so a partially-created rule set is retried during cleanup.
            markRootSmbRuleInstalled(true)
            val (forward, probe) = RootSmbForwarder.installAndProbe(s.boundPort, localIps)
            android.util.Log.i("PocketDAV-RootSMB", "install: ${forward.output}")
            android.util.Log.i("PocketDAV-RootSMB", "local probe: ${probe.output}")
            if (!forward.success || !probe.success) {
                s.stop()
                val cleanup = RootSmbForwarder.remove()
                android.util.Log.e("PocketDAV-RootSMB", "startup failed: forward=${forward.output}; probe=${probe.output}; cleanup=${cleanup.output}")
                if (cleanup.success) markRootSmbRuleInstalled(false)
                val failure = if (!forward.success) forward.output else probe.output
                val cleanupNote = if (cleanup.success) "" else "；转发规则清理失败：${cleanup.output.ifBlank { "请检查 Root 授权。" }}"
                "Root SMB 445 未通过实际连接检查：$failure$cleanupNote"
            } else {
                rootSmb = s
                rootSmbForwardingInstalled = true
                markRootSmbRuleInstalled(true)
                null
            }
        } catch (e: Throwable) {
            started?.stop()
            val cleanup = runCatching { RootSmbForwarder.remove() }.getOrNull()
            if (cleanup?.success == true) markRootSmbRuleInstalled(false)
            e.message ?: e.toString()
        }
    }

    private fun SmbEvent.toRequestEvent() = RequestEvent(
        id = 0,
        time = System.currentTimeMillis(),
        method = when (kind) {
            SmbEvent.Kind.READ -> "GET"
            SmbEvent.Kind.WRITE -> "PUT"
            SmbEvent.Kind.DELETE -> "DELETE"
            SmbEvent.Kind.MKDIR -> "MKCOL"
            SmbEvent.Kind.RENAME -> "MOVE"
        },
        path = path,
        status = 200,
        client = client,
        bytesIn = bytesIn,
        bytesOut = bytesOut,
        durationMs = 0,
    )

    @Synchronized
    private fun writeTools(ip: String?) {
        val root = toolsRoot ?: return
        val s = active ?: return
        WindowsTools.write(
            root,
            WindowsTools.Params(
                ip = ip,
                davPort = s.port,
                davUser = s.username.takeIf { s.requireAuth },
                davLetter = s.driveLetter,
                smbPort = when {
                    rootSmb != null && rootSmbForwardingInstalled -> RootSmbForwarder.EXTERNAL_PORT
                    smb != null -> s.smbPort
                    else -> null
                },
                smbUser = s.username,
                smbLetter = s.smbDriveLetter,
                smbShare = SmbConfig.DEFAULT_SHARE,
                smbRootMode = rootSmb != null && rootSmbForwardingInstalled,
            ),
        )
    }

    private fun cleanupStaleRootSmbRule(): String? {
        // Clear the previous process's redirect before rebinding an ephemeral backend port.
        // Root mode will install a fresh rule after its new SMB socket has started.
        if (!wasRootSmbRuleInstalled()) return null
        val result = RootSmbForwarder.remove()
        if (result.success) {
            markRootSmbRuleInstalled(false)
            return null
        }
        return "上次 Root SMB 的 445 转发/防火墙规则未能清理：${result.output.ifBlank { "请检查 Root 授权。" }}"
    }

    private fun wasRootSmbRuleInstalled(): Boolean =
        getSharedPreferences("root_smb_runtime", MODE_PRIVATE).getBoolean("forwarding_installed", false)

    private fun markRootSmbRuleInstalled(installed: Boolean) {
        getSharedPreferences("root_smb_runtime", MODE_PRIVATE)
            .edit().putBoolean("forwarding_installed", installed).commit()
    }

    @Synchronized
    private fun stopSmbAndTools() {
        if (rootSmbForwardingInstalled || wasRootSmbRuleInstalled()) {
            val cleanup = runCatching { RootSmbForwarder.remove() }.getOrNull()
            if (cleanup?.success == true) markRootSmbRuleInstalled(false)
        }
        rootSmbForwardingInstalled = false
        rootSmb?.let { runCatching { it.stop() } }
        rootSmb = null
        smb?.let { runCatching { it.stop() } }
        smb = null
        toolsRoot?.let { WindowsTools.remove(it) }
        toolsRoot = null
        active = null
    }

    // ------------------------------------------------------------ notification

    private fun startInForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun updateNotification() {
        val info = ServerState.info.value
        val ip = info.addresses.firstOrNull()?.ip
        val text = if (ip != null) "\\\\$ip@${info.port}\\DavWWWRoot" else "等待 Wi-Fi 连接…"
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "WebDAV 服务", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "PocketDAV 正在共享文件时显示此通知"
                    setShowBadge(false)
                },
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, DavService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("正在通过 WebDAV 共享文件")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "停止共享", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "server"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_START = "com.pocketdav.app.START"
        private const val ACTION_STOP = "com.pocketdav.app.STOP"

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, DavService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, DavService::class.java).setAction(ACTION_STOP))
        }
    }
}
