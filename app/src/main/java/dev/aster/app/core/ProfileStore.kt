package dev.aster.app.core

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import dev.aster.app.data.AsterSettings
import dev.aster.app.data.Profile
import libclash.Libclash
import org.json.JSONArray
import org.json.JSONObject
import org.yaml.snakeyaml.Yaml
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException

/** Serves the downloaded subscription file to the core for validation. */
class ImportFileProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        val name = uri.lastPathSegment ?: return null
        val file = File(File(ctx.cacheDir, "imports"), name)
        if (!file.isFile) return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String = "application/yaml"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}

object ProfileStore {
    private const val PREFS = "aster"
    private const val KEY_PROFILES = "profiles"
    private const val KEY_ACTIVE = "active_profile"
    private val taskIds = AtomicLong(System.currentTimeMillis())

    fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun root(context: Context): File = File(context.filesDir, "profiles").apply { mkdirs() }

    fun dir(context: Context, id: String): File = File(root(context), id).apply { mkdirs() }

    fun configFile(context: Context, id: String): File = File(dir(context, id), "config.yaml")

    fun list(context: Context): MutableList<Profile> {
        val raw = prefs(context).getString(KEY_PROFILES, null) ?: return mutableListOf()
        return try {
            val array = JSONArray(raw)
            MutableList(array.length()) { index ->
                val o = array.getJSONObject(index)
                Profile(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    url = o.optString("url", ""),
                    updated = o.optLong("updated", 0L),
                    nodes = o.optInt("nodes", 0),
                    source = o.optString("source", "订阅"),
                    upload = o.optLong("upload", 0L),
                    download = o.optLong("download", 0L),
                    total = o.optLong("total", 0L),
                    expire = o.optLong("expire", 0L),
                )
            }
        } catch (t: Throwable) {
            mutableListOf()
        }
    }

    fun saveList(context: Context, profiles: List<Profile>) {
        val array = JSONArray()
        profiles.forEach { p ->
            array.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("url", p.url)
                    .put("updated", p.updated)
                    .put("nodes", p.nodes)
                    .put("source", p.source)
                    .put("upload", p.upload)
                    .put("download", p.download)
                    .put("total", p.total)
                    .put("expire", p.expire),
            )
        }
        prefs(context).edit().putString(KEY_PROFILES, array.toString()).apply()
    }

    fun activeId(context: Context): String? = prefs(context).getString(KEY_ACTIVE, null)

    fun setActive(context: Context, id: String) {
        prefs(context).edit().putString(KEY_ACTIVE, id).apply()
    }

    fun find(context: Context, id: String?): Profile? =
        list(context).firstOrNull { it.id == id }

    fun ensureDefault(context: Context): Profile {
        val existing = list(context)
        if (existing.isNotEmpty()) return existing.first()
        val id = "default"
        val yaml = ConfigBuilder.ensureDefaultProfile(context)
            ?: throw IllegalStateException("内置配置生成失败")
        val file = configFile(context, id)
        file.parentFile?.mkdirs()
        file.writeText(yaml)
        val profile = Profile(
            id = id,
            name = "直连（内置）",
            url = "",
            updated = System.currentTimeMillis(),
            nodes = 0,
            source = "内置",
        )
        saveList(context, listOf(profile))
        setActive(context, id)
        return profile
    }

    fun runtimeBytes(context: Context, id: String): ByteArray {
        val text = configFile(context, id).readText()
        val patched = ConfigBuilder.patch(text, AsterSettings.load(context))
        return ConfigBuilder.absolutizeProviders(patched, dir(context, id)).toByteArray()
    }

    fun loadIntoCore(context: Context, id: String): String? {
        val profile = find(context, id) ?: return "配置不存在"
        return try {
            val bytes = runtimeBytes(context, profile.id)
            val error = Core.loadConfigBlocking(dir(context, profile.id), bytes)
            if (error == null) setActive(context, id)
            error
        } catch (t: Throwable) {
            t.message ?: "配置加载失败"
        }
    }

    fun delete(context: Context, id: String): Boolean {
        val profiles = list(context)
        if (profiles.size <= 1) return false
        val dir = dir(context, id)
        dir.deleteRecursively()
        val kept = profiles.filterNot { it.id == id }
        saveList(context, kept)
        if (activeId(context) == id) {
            setActive(context, kept.first().id)
        }
        return true
    }

    // ------------------------------------------------------------ import paths

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    fun importUrl(
        context: Context,
        url: String,
        name: String,
        onProgress: (String, Int, Int) -> Unit,
        onDone: (String?, Profile?) -> Unit,
    ) {
        val id = newId()
        val staging = File(context.cacheDir, "staging-$id")
        Thread {
            try {
                onProgress("下载订阅", 0, 0)
                val normalizedUrl = SubscriptionFetcher.normalizeUrl(url)
                val settings = AsterSettings.load(context)
                val fetched = SubscriptionFetcher.fetchConfig(
                    context,
                    normalizedUrl,
                    settings.subscriptionUa,
                )
                val text = fetched.content
                onProgress("校验配置", 0, 0)
                staging.mkdirs()
                validateWithCore(context, staging, text) { error ->
                    if (error != null) {
                        staging.deleteRecursively()
                        onDone("配置校验失败：$error", null)
                        return@validateWithCore
                    }
                    try {
                        val finalText = File(staging, "config.yaml").readText()
                        ConfigBuilder.patch(finalText, AsterSettings.load(context))
                        val host = runCatching { java.net.URI(normalizedUrl).host }.getOrNull()
                        // Clash Verge-style fallback: use the URL file name when it
                        // carries an extension, otherwise fall back to the host.
                        val pathName = runCatching {
                            val last = java.net.URI(normalizedUrl).path.orEmpty().substringAfterLast('/')
                            if (last.contains('.') && last.substringBeforeLast('.').isNotBlank()) {
                                last.substringBeforeLast('.')
                            } else {
                                null
                            }
                        }.getOrNull()
                        val profile = Profile(
                            id = id,
                            name = name.ifBlank { pathName ?: host ?: "subscription_${System.currentTimeMillis()}" },
                            url = normalizedUrl,
                            updated = System.currentTimeMillis(),
                            nodes = ConfigBuilder.countProxies(finalText),
                            source = "订阅",
                            upload = fetched.upload,
                            download = fetched.download,
                            total = fetched.total,
                            expire = fetched.expire,
                        )
                        val target = dir(context, id)
                        target.mkdirs()
                        staging.copyRecursively(target, overwrite = true)
                        staging.deleteRecursively()
                        saveList(context, list(context) + profile)
                        onDone(null, profile)
                    } catch (t: Throwable) {
                        staging.deleteRecursively()
                        onDone(friendly(t), null)
                    }
                }
            } catch (t: Throwable) {
                staging.deleteRecursively()
                onDone(friendly(t), null)
            }
        }.apply { isDaemon = true }.start()
    }

    fun importFile(
        context: Context,
        uri: Uri,
        name: String,
        onDone: (String?, Profile?) -> Unit,
    ) {
        val id = newId()
        val staging = File(context.cacheDir, "staging-$id")
        Thread {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("无法读取所选文件")
                val text = SubscriptionFetcher.normalizeLocalContent(String(bytes, Charsets.UTF_8))
                staging.mkdirs()
                validateWithCore(context, staging, text) { error ->
                    if (error != null) {
                        staging.deleteRecursively()
                        onDone("配置校验失败：$error", null)
                        return@validateWithCore
                    }
                    try {
                        val finalText = File(staging, "config.yaml").readText()
                        ConfigBuilder.patch(finalText, AsterSettings.load(context))
                        val profile = Profile(
                            id = id,
                            name = name.ifBlank { "本地配置" },
                            url = "",
                            updated = System.currentTimeMillis(),
                            nodes = ConfigBuilder.countProxies(finalText),
                            source = "文件",
                        )
                        val target = dir(context, id)
                        target.mkdirs()
                        staging.copyRecursively(target, overwrite = true)
                        staging.deleteRecursively()
                        saveList(context, list(context) + profile)
                        onDone(null, profile)
                    } catch (t: Throwable) {
                        staging.deleteRecursively()
                        onDone(friendly(t), null)
                    }
                }
            } catch (t: Throwable) {
                staging.deleteRecursively()
                onDone(friendly(t), null)
            }
        }.apply { isDaemon = true }.start()
    }

    fun update(
        context: Context,
        id: String,
        onDone: (String?, Profile?) -> Unit,
    ) {
        val profile = find(context, id) ?: return onDone("配置不存在", null)
        if (profile.url.isBlank()) return onDone("该配置没有订阅地址", null)
        val staging = File(context.cacheDir, "staging-$id")
        Thread {
            try {
                val settings = AsterSettings.load(context)
                val fetched = SubscriptionFetcher.fetchConfig(
                    context,
                    profile.url,
                    settings.subscriptionUa,
                )
                val text = fetched.content
                staging.mkdirs()
                validateWithCore(context, staging, text) { error ->
                    if (error != null) {
                        staging.deleteRecursively()
                        onDone("配置校验失败：$error", null)
                        return@validateWithCore
                    }
                    try {
                        val target = dir(context, id)
                        target.mkdirs()
                        staging.copyRecursively(target, overwrite = true)
                        staging.deleteRecursively()
                        val finalText = configFile(context, id).readText()
                        ConfigBuilder.patch(finalText, AsterSettings.load(context))
                        val updated = profile.copy(
                            updated = System.currentTimeMillis(),
                            nodes = ConfigBuilder.countProxies(finalText),
                            upload = fetched.upload,
                            download = fetched.download,
                            total = fetched.total,
                            expire = fetched.expire,
                        )
                        saveList(context, list(context).map { if (it.id == id) updated else it })
                        onDone(null, updated)
                    } catch (t: Throwable) {
                        staging.deleteRecursively()
                        onDone(friendly(t), null)
                    }
                }
            } catch (t: Throwable) {
                staging.deleteRecursively()
                onDone(friendly(t), null)
            }
        }.apply { isDaemon = true }.start()
    }

    // ----------------------------------------------------------------- helpers

    /**
     * Hands the downloaded bytes to the real core for validation. The core opens
     * them through ImportFileProvider and writes the validated config.yaml into
     * [staging]; providers are prefetched by us beforehand when possible.
     */
    private fun validateWithCore(
        context: Context,
        staging: File,
        text: String,
        onResult: (String?) -> Unit,
    ) {
        val imports = File(context.cacheDir, "imports").apply { mkdirs() }
        val source = File(imports, "source-${System.nanoTime()}.yaml")
        source.writeText(text)
        val uri = Uri.parse("content://${context.packageName}.imports/${source.name}")
        val task = taskIds.incrementAndGet()
        try {
            Libclash.fetchAndValid(
                object : libclash.FetchCallback {
                    override fun report(statusJSON: String) = Unit

                    override fun complete(error: String) {
                        source.delete()
                        onResult(error.ifEmpty { null })
                    }
                },
                task,
                staging.absolutePath,
                uri.toString(),
                "{\"force\":true}",
            )
        } catch (t: Throwable) {
            source.delete()
            onResult(t.message ?: "内核校验失败")
        }
    }

    private fun friendly(t: Throwable): String {
        android.util.Log.e("AsterSub", "subscription failure", t)
        return t.message ?: t.javaClass.simpleName
    }
}