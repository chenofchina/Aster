package dev.aster.app.core

import android.content.Context
import android.net.Uri
import android.os.Build
import dev.aster.app.BuildConfig
import libclash.Libclash
import libclash.Traffic
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Thin, process-wide wrapper around the embedded Mihomo core (libclash).
 * All JNI entry points are synchronous except load/fetch/update which complete
 * on worker threads; callers must marshal results back to their own thread.
 */
object Core {
    private const val TAG = "AsterCore"

    private lateinit var appContext: Context
    private var initialized = false
    private var loaded = false

    val homeDir: File
        get() = File(appContext.filesDir, "core").apply { mkdirs() }

    val coreVersion: String
        get() = runCatching { Libclash.coreVersion() }.getOrDefault("")

    @Synchronized
    fun init(context: Context): Boolean {
        if (initialized) return true
        appContext = context.applicationContext
        homeDir.mkdirs()
        return try {
            prepareGeodata()
            go.Seq.setContext(appContext)
            Libclash.init(
                homeDir.absolutePath,
                BuildConfig.VERSION_NAME,
                Build.VERSION.SDK_INT,
                libclash.ContentResolver { uri: String ->
                    appContext.contentResolver
                        .openFileDescriptor(Uri.parse(uri), "r")
                        ?.detachFd() ?: -1
                },
            )
            initialized = true
            true
        } catch (t: Throwable) {
            initialized = false
            false
        }
    }

    private fun prepareGeodata() {
        val home = homeDir
        listOf("Country.mmdb", "GeoSite.dat").forEach { name ->
            val target = File(home, name)
            if (target.isFile && target.length() > 1024) return@forEach
            runCatching {
                appContext.assets.open("geodata/$name").use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
    }

    fun isLoaded(): Boolean = loaded

    /** Applies a full config in memory; keeps providers under [profileDir]. */
    fun loadConfig(profileDir: File, bytes: ByteArray, onResult: (String?) -> Unit) {
        Libclash.loadFromBytes(
            { error ->
                loaded = error.isEmpty()
                onResult(error.ifEmpty { null })
            },
            profileDir.absolutePath,
            bytes,
        )
    }

    fun loadConfigBlocking(profileDir: File, bytes: ByteArray, timeoutSec: Long = 20): String? {
        val latch = CountDownLatch(1)
        var result: String? = null
        loadConfig(profileDir, bytes) { error ->
            result = error
            latch.countDown()
        }
        latch.await(timeoutSec, TimeUnit.SECONDS)
        return result
    }

    fun startTun(
        fd: Int,
        stack: String,
        gateway: String,
        dns: String,
        protector: libclash.TunInterface,
    ) {
        Libclash.startTun(fd, stack, gateway, "", dns, protector)
    }

    fun stopTun() {
        runCatching { Libclash.stopTun() }
    }

    fun reset() {
        runCatching { Libclash.reset() }
        loaded = false
    }

    fun queryProxies(): JSONObject = JSONObject(Libclash.queryProxies())

    fun queryConnections(): JSONObject = JSONObject(Libclash.queryConnections())

    fun queryProviders(): JSONArray =
        runCatching { JSONArray(Libclash.queryProviders()) }.getOrDefault(JSONArray())

    fun queryProvider(kind: String, name: String): JSONObject? =
        runCatching { JSONObject(Libclash.queryProvider(kind, name)) }.getOrNull()

    fun queryMode(): String =
        runCatching {
            JSONObject(Libclash.queryTunnelState()).optString("mode", "rule")
        }.getOrDefault("rule")

    fun queryNow(): Traffic = Libclash.queryTrafficNow()

    fun queryTotal(): Traffic = Libclash.queryTrafficTotal()

    fun queryMemory(): Long = runCatching { Libclash.queryMemory() }.getOrDefault(0L)

    fun queryConnectionCount(): Int = runCatching { Libclash.queryConnectionCount() }.getOrDefault(0)

    fun selectProxy(group: String, name: String): Boolean =
        runCatching { Libclash.patchSelector(group, name) }.getOrDefault(false)

    fun closeConnection(id: String): Boolean =
        runCatching { Libclash.closeConnection(id) }.getOrDefault(false)

    fun closeAllConnections() {
        runCatching { Libclash.closeAllConnections() }
    }

    fun groupDelay(group: String, url: String, timeoutMs: Int): JSONObject? =
        runCatching {
            val json = JSONObject(Libclash.queryGroupDelay(group, url, timeoutMs, ""))
            if (json.has("error")) null else json
        }.getOrNull()

    fun proxyDelay(name: String, url: String, timeoutMs: Int): Int? =
        runCatching {
            JSONObject(Libclash.queryProxyDelay(name, url, timeoutMs, "")).optInt("delay", -1)
        }.getOrNull()?.takeIf { it > 0 }
}