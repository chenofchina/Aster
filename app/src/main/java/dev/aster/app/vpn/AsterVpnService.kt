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
import kotlinx.coroutines.launch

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
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aster)
            .setContentTitle("Aster")
            .setContentText("VPN 已启用")
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(pending)
            .addAction(0, "断开", stop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}