package dev.aster.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.aster.app.MainActivity
import dev.aster.app.R
import dev.aster.app.core.Core
import dev.aster.app.core.ProfileStore
import dev.aster.app.data.AsterSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

object VpnState {
    var connected by mutableStateOf(false)
    var starting by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
}

class AsterVpnService : VpnService() {

    companion object {
        const val ACTION_START = "dev.aster.app.action.START"
        const val ACTION_STOP = "dev.aster.app.action.STOP"
        private const val CHANNEL_ID = "aster_vpn"
        private const val NOTIFICATION_ID = 1001
        private const val GATEWAY_V4 = "172.19.0.1"
        private const val GATEWAY_V6 = "fdfe:dcba:9876::1"
        private const val DNS_V4 = "172.19.0.2"

        fun start(context: Context) {
            val intent = Intent(context, AsterVpnService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AsterVpnService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var statusJob: Job? = null
    private var tun: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        createChannel()
        startAsForeground()
        startVpn()
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun startVpn() {
        if (job?.isActive == true) return
        main.post {
            VpnState.starting = true
            VpnState.error = null
        }
        job = scope.launch {
            try {
                Core.init(this@AsterVpnService)
                val profileId = ProfileStore.activeId(this@AsterVpnService)
                    ?: ProfileStore.ensureDefault(this@AsterVpnService).id
                val loadError = ProfileStore.loadIntoCore(this@AsterVpnService, profileId)
                if (loadError != null) throw IllegalStateException(loadError)

                val settings = AsterSettings.load(this@AsterVpnService)
                tun = establish(settings)
                    ?: throw IllegalStateException("无法建立 VPN 接口")

                val dns = DNS_V4
                val gateway = if (settings.ipv6) "$GATEWAY_V4/30,$GATEWAY_V6/126" else "$GATEWAY_V4/30"
                Core.startTun(
                    tun!!.fd,
                    settings.stack,
                    gateway,
                    dns,
                    object : libclash.TunInterface {
                        override fun markSocket(fd: Int) {
                            protect(fd)
                        }

                        override fun querySocketUid(
                            protocol: Int,
                            source: String,
                            target: String,
                        ): Int = -1
                    },
                )
                // The core retains a duplicate; our descriptor is no longer needed.
                tun?.close()
                tun = null
                main.post {
                    VpnState.connected = true
                    VpnState.starting = false
                }
                startStatusUpdates()
            } catch (t: Throwable) {
                Core.stopTun()
                runCatching { tun?.close() }
                tun = null
                val message = t.message ?: t.javaClass.simpleName
                main.post {
                    VpnState.error = message
                    VpnState.connected = false
                    VpnState.starting = false
                }
                stopSelf()
            }
        }
    }

    private fun establish(settings: AsterSettings): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("Aster")
            .setMtu(9000)
            .addAddress("$GATEWAY_V4", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(DNS_V4)
            .setBlocking(false)

        if (settings.ipv6) {
            builder.addAddress(GATEWAY_V6, 126)
            builder.addRoute("::", 0)
        }

        // The host app must bypass the tunnel, otherwise core sockets loop back.
        runCatching { builder.addDisallowedApplication(packageName) }

        val selected = settings.apps.filter { it != packageName }
        if (selected.isNotEmpty() && settings.appMode == "代理选中") {
            selected.forEach { pkg -> runCatching { builder.addAllowedApplication(pkg) } }
            runCatching { builder.addDisallowedApplication(packageName) }
        } else if (settings.appMode == "绕过选中") {
            selected.forEach { pkg -> runCatching { builder.addDisallowedApplication(pkg) } }
        }

        return builder.establish()
    }

    private fun shutdown() {
        statusJob?.cancel()
        Core.stopTun()
        runCatching { tun?.close() }
        tun = null
        main.post {
            VpnState.connected = false
            VpnState.starting = false
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        shutdown()
        super.onRevoke()
    }

    override fun onDestroy() {
        statusJob?.cancel()
        job?.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Aster 连接",
            NotificationManager.IMPORTANCE_LOW,
        ).apply { setShowBadge(false) }
        manager.createNotificationChannel(channel)
    }

    private fun startStatusUpdates() {
        statusJob?.cancel()
        statusJob = scope.launch {
            while (isActive) {
                if (NotificationManagerCompat.from(this@AsterVpnService).areNotificationsEnabled()) {
                    runCatching {
                        NotificationManagerCompat.from(this@AsterVpnService)
                            .notify(NOTIFICATION_ID, buildNotification())
                    }
                }
                delay(2_000)
            }
        }
    }

    private fun buildNotification(): Notification {
        val pending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, AsterVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val connected = VpnState.connected
        val now = runCatching { Core.queryNow() }.getOrNull()
        val total = runCatching { Core.queryTotal() }.getOrNull()
        val connections = runCatching { Core.queryConnectionCount() }.getOrDefault(0)
        val memory = runCatching { Core.queryMemory() }.getOrDefault(0L)
        val mode = runCatching { Core.queryMode() }.getOrDefault("rule")
        val node = if (connected) currentNode() else null

        val title = when {
            !connected -> "Aster · 正在连接"
            node != null -> "Aster · $node"
            else -> "Aster · 已连接"
        }
        val content = if (connected && now != null) {
            "↓ ${rate(now.download)}  ↑ ${rate(now.upload)}  ·  $connections 连接"
        } else {
            "VPN 已启用"
        }
        val bigText = buildString {
            append("模式：").append(modeLabel(mode)).append('\n')
            if (node != null) append("当前节点：").append(node).append('\n')
            if (now != null) {
                append("实时速度：↓ ").append(rate(now.download))
                    .append("  ↑ ").append(rate(now.upload)).append('\n')
            }
            if (total != null) {
                append("本次流量：↓ ").append(size(total.download))
                    .append("  ↑ ").append(size(total.upload)).append('\n')
            }
            append("活动连接：").append(connections).append('\n')
            append("进程内存：").append(size(memory))
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aster)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setSubText("Mihomo ${Core.coreVersion}")
            .setOngoing(true)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pending)
            .addAction(0, "打开", pending)
            .addAction(0, "断开", stop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun currentNode(): String? {
        return runCatching {
            val proxies = Core.queryProxies().optJSONObject("proxies") ?: return null
            val names = proxies.keys().asSequence().toList()
            val byName = names.mapNotNull { name ->
                proxies.optJSONObject(name)?.let { name to it }
            }.toMap()
            val groups = setOf("selector", "urltest", "fallback", "loadbalance", "relay")

            fun resolve(name: String, depth: Int = 0): String {
                val proxy = byName[name] ?: return name
                if (depth >= 5 || proxy.optString("type").lowercase() !in groups) return name
                val next = proxy.optString("now")
                return if (next.isBlank() || next == name) name else resolve(next, depth + 1)
            }

            for (name in names) {
                if (name.equals("GLOBAL", ignoreCase = true)) continue
                val proxy = byName[name] ?: continue
                if (!proxy.optString("type").equals("selector", ignoreCase = true)) continue
                val now = proxy.optString("now")
                if (now.isBlank() || now.equals("DIRECT", true) || now.equals("REJECT", true)) continue
                return resolve(now)
            }
            null
        }.getOrNull()
    }

    private fun modeLabel(mode: String): String = when (mode.lowercase()) {
        "global" -> "全局"
        "direct" -> "直连"
        else -> "规则"
    }

    private fun rate(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB/s", bytes / 1048576.0)
        bytes >= 1024 -> String.format(Locale.US, "%.1f KB/s", bytes / 1024.0)
        else -> "$bytes B/s"
    }

    private fun size(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}