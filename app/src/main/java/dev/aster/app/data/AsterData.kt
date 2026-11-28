package dev.aster.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.aster.app.R
import dev.aster.app.core.ConfigBuilder
import dev.aster.app.core.Core
import dev.aster.app.core.MemoryMetrics
import dev.aster.app.core.ProcessMemory
import dev.aster.app.core.ProfileStore
import dev.aster.app.theme.ThemeMode
import dev.aster.app.vpn.AsterVpnService
import dev.aster.app.vpn.VpnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.OffsetDateTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

enum class Tab(val label: String, val icon: Int) {
    Home("首页", R.drawable.ic_home),
    Proxies("代理", R.drawable.ic_network),
    Conns("连接", R.drawable.ic_swap),
    Profiles("配置", R.drawable.ic_file),
    Settings("设置", R.drawable.ic_sliders),
}

enum class SubPage { Dns, Apps, Res, Adv }

data class Profile(
    val id: String,
    val name: String,
    val url: String,
    val updated: Long,
    val nodes: Int,
    val source: String,
    val upload: Long = 0L,
    val download: Long = 0L,
    val total: Long = 0L,
    val expire: Long = 0L,
)

data class ProxyNode(
    val name: String,
    val type: String,
    val delay: Int?,
)

data class GroupState(
    val name: String,
    val type: String,
    val now: String,
    val all: List<String>,
) {
    val manual: Boolean
        get() = type.equals("Selector", true) || type.equals("Fallback", true) ||
            type.equals("LoadBalance", true) || type.equals("Relay", true)
}

data class Conn(
    val id: String,
    val host: String,
    val proc: String,
    val proto: String,
    val up: Long,
    val down: Long,
    val rule: String,
    val chain: String,
    val dur: String,
)

data class AppEntry(
    val packageName: String,
    val label: String,
)

data class AsterSettings(
    val mode: String = "rule",
    val allowLan: Boolean = false,
    val ipv6: Boolean = true,
    val dnsMode: String = "fake-ip",
    val logLevel: String = "info",
    val stack: String = "gvisor",
    val appMode: String = "代理选中",
    val apps: Set<String> = emptySet(),
    val notification: Boolean = true,
    val subscriptionUa: String = "clash.meta",
) {
    fun store(context: Context) {
        ProfileStore.prefs(context).edit()
            .putString("mode", mode)
            .putBoolean("allow_lan", allowLan)
            .putBoolean("ipv6", ipv6)
            .putString("dns_mode", dnsMode)
            .putString("log_level", logLevel)
            .putString("stack", stack)
            .putString("app_mode", appMode)
            .putStringSet("apps", apps)
            .putBoolean("notification", notification)
            .putString("subscription_ua", subscriptionUa)
            .apply()
    }

    companion object {
        fun load(context: Context): AsterSettings {
            val p = ProfileStore.prefs(context)
            val storedUa = p.getString("subscription_ua", "clash.meta") ?: "clash.meta"
                val knownUas = setOf(
                    "clash.meta",
                    "Clash/2.0.0",
                    "Mihomo/1.14.0",
                    "clash-verge/v2.3.2",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36",
                )
                return AsterSettings(
                    mode = p.getString("mode", "rule") ?: "rule",
                    allowLan = p.getBoolean("allow_lan", false),
                    ipv6 = p.getBoolean("ipv6", true),
                    dnsMode = p.getString("dns_mode", "fake-ip") ?: "fake-ip",
                    logLevel = when (val raw = p.getString("log_level", "info") ?: "info") {
                        "warn" -> "warning"
                        "trace" -> "debug"
                        "info", "warning", "error", "debug", "silent" -> raw
                        else -> "info"
                    },
                    stack = p.getString("stack", "gvisor") ?: "gvisor",
                    appMode = p.getString("app_mode", "代理选中") ?: "代理选中",
                    apps = p.getStringSet("apps", emptySet()) ?: emptySet(),
                    notification = p.getBoolean("notification", true),
                    subscriptionUa = if (storedUa in knownUas) storedUa else "clash.meta",
                )
        }
    }
}

class TrafficState {
    var down by mutableStateOf(List(48) { 0f })
    var up by mutableStateOf(List(48) { 0f })

    val lastDown: Float get() = down.lastOrNull() ?: 0f
    val lastUp: Float get() = up.lastOrNull() ?: 0f

    fun push(downRate: Float, upRate: Float) {
        down = (down + downRate).takeLast(48)
        up = (up + upRate).takeLast(48)
    }
}

sealed interface SheetSpec {
    data object GroupPicker : SheetSpec
    data object Import : SheetSpec
    data object ManageProfile : SheetSpec
    data class ConnDetail(val conn: Conn) : SheetSpec
}

data class DialogSpec(
    val title: String,
    val message: String,
    val okText: String,
    val danger: Boolean = false,
    val onOk: (() -> Unit)? = null,
)

fun fmtSize(bytes: Long): String {
    val kb = bytes / 1024.0
    return when {
        kb >= 1024 * 1024 -> String.format(Locale.US, "%.2f GB", kb / 1024 / 1024)
        kb >= 1024 -> String.format(Locale.US, "%.1f MB", kb / 1024)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}

fun fmtProfileTime(epoch: Long): String {
    if (epoch <= 0) return "未更新"
    val f = java.text.SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
    return f.format(java.util.Date(epoch))
}

fun durText(startIso: String): String {
    return try {
        val start = OffsetDateTime.parse(startIso).toInstant().toEpochMilli()
        val seconds = ((System.currentTimeMillis() - start) / 1000).coerceAtLeast(0)
        when {
            seconds < 60 -> "${seconds} 秒"
            seconds < 3600 -> "${seconds / 60} 分 ${seconds % 60} 秒"
            else -> "${seconds / 3600} 时 ${seconds % 3600 / 60} 分"
        }
    } catch (t: Throwable) {
        "—"
    }
}

class AsterState(val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = ProfileStore.prefs(context)

    var tab by mutableStateOf(Tab.Home)
    var sub by mutableStateOf<SubPage?>(null)
    var theme by mutableStateOf(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) }
            ?: ThemeMode.Follow,
    )

    var settings by mutableStateOf(AsterSettings.load(context))

    var coreReady by mutableStateOf(false)
    var coreVersion by mutableStateOf("")
    var coreError by mutableStateOf<String?>(null)
    var runtimeMode by mutableStateOf("rule")

    var groups by mutableStateOf<List<GroupState>>(emptyList())
    var proxies by mutableStateOf<Map<String, ProxyNode>>(emptyMap())
    var groupName by mutableStateOf<String?>(null)

    var conns by mutableStateOf<List<Conn>>(emptyList())
    var memoryBytes by mutableStateOf(0L)
    var memoryMetrics by mutableStateOf<MemoryMetrics?>(null)
    var totalDown by mutableStateOf(0L)
    var totalUp by mutableStateOf(0L)
    var connDownTotal by mutableStateOf(0L)
    var connUpTotal by mutableStateOf(0L)

    var profiles by mutableStateOf<List<Profile>>(emptyList())
    var activeId by mutableStateOf<String?>(null)
    var apps by mutableStateOf<List<AppEntry>>(emptyList())

    var proxyQuery by mutableStateOf("")
    var proxySort by mutableStateOf("默认")
    var connQuery by mutableStateOf("")
    var connFilter by mutableStateOf("全部")
    var appQuery by mutableStateOf("")
    var busy by mutableStateOf(false)
    var updateProgress by mutableStateOf<Float?>(null)
    var importProgress by mutableStateOf<String?>(null)

    var sheet by mutableStateOf<SheetSpec?>(null)
    var dialog by mutableStateOf<DialogSpec?>(null)

    var bootstrapped by mutableStateOf(false)
    var sessionStart by mutableStateOf(0L)

    val traffic = TrafficState()
    private var tickCount = 0

    val connected: Boolean get() = VpnState.connected
    val starting: Boolean get() = VpnState.starting
    val vpnError: String? get() = VpnState.error

    val modeLabel: String
        get() = when (settings.mode) {
            "global" -> "全局"
            "direct" -> "直连"
            else -> "规则"
        }

    fun go(tab: Tab) {
        if (this.tab != tab) {
            this.tab = tab
            sub = null
            sheet = null
            proxyQuery = ""
            connQuery = ""
        } else if (sub != null) {
            sub = null
        }
    }

    fun bootstrap() {
        if (bootstrapped) return
        bootstrapped = true
        profiles = ProfileStore.list(context)
        if (profiles.isEmpty()) {
            ProfileStore.ensureDefault(context)
            profiles = ProfileStore.list(context)
        }
        activeId = ProfileStore.activeId(context)
        reloadApps()
        scope.launch {
            val ok = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { Core.init(context) }.getOrDefault(false)
            }
            if (!ok) {
                coreError = "内核初始化失败"
                return@launch
            }
            coreVersion = "${Core.coreVersion}"
            val id = activeId ?: profiles.firstOrNull()?.id
            if (id != null) {
                val error = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    ProfileStore.loadIntoCore(context, id)
                }
                if (error != null) coreError = error else {
                    activeId = id
                    sessionStart = System.currentTimeMillis()
                    coreReady = true
                    applyModeOverride()
                }
            }
            refreshNow()
        }
    }

    fun refreshNow() {
        if (!Core.isLoaded()) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                parseProxies(Core.queryProxies())
                parseConnections(Core.queryConnections())
                runtimeMode = Core.queryMode()
                memoryBytes = Core.queryMemory()
                memoryMetrics = ProcessMemory.sample(memoryBytes)
            }.onFailure { coreError = it.message }
        }
    }

    /** Manual/entry refresh used by the proxies page. */
    fun refreshProxies() {
        if (!Core.isLoaded()) return
        scope.launch(Dispatchers.IO) {
            runCatching { parseProxies(Core.queryProxies()) }
                .onFailure { coreError = it.message ?: "刷新节点失败" }
        }
    }

    private fun parseProxies(json: JSONObject) {
        val obj = json.optJSONObject("proxies") ?: return
        val map = mutableMapOf<String, ProxyNode>()
        val list = mutableListOf<GroupState>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val p = obj.optJSONObject(name) ?: continue
            val type = p.optString("type", "")
            val delay = p.optJSONArray("history")?.let { h ->
                if (h.length() > 0) {
                    val d = h.getJSONObject(h.length() - 1).optInt("delay", 0)
                    d.takeIf { it > 0 }
                } else null
            }
            map[name] = ProxyNode(name, type, delay)
            when (type.lowercase()) {
                "selector", "urltest", "fallback", "loadbalance", "relay" -> {
                    val all = p.optJSONArray("all")?.let { arr ->
                        List(arr.length()) { arr.optString(it) }
                    } ?: emptyList()
                    list += GroupState(name, type, p.optString("now", ""), all)
                }
            }
        }

        // Provider-backed nodes are not part of the proxies object; enrich the map
        // so protocol labels and delays resolve for them too.
        val missing = list.flatMap { it.all }.filter { it.isNotBlank() && it !in map }.toSet()
        if (missing.isNotEmpty()) {
            runCatching {
                val providers = Core.queryProviders()
                for (i in 0 until providers.length()) {
                    val providerName = providers.optJSONObject(i)?.optString("name").orEmpty()
                    if (providerName.isBlank()) continue
                    val detail = Core.queryProvider("Proxy", providerName) ?: continue
                    val proxies = detail.optJSONArray("proxies") ?: continue
                    for (j in 0 until proxies.length()) {
                        val np = proxies.optJSONObject(j) ?: continue
                        val name = np.optString("name")
                        if (name.isBlank() || name in map) continue
                        val delay = np.optJSONArray("history")?.let { h ->
                            if (h.length() > 0) {
                                h.getJSONObject(h.length() - 1).optInt("delay", 0).takeIf { it > 0 }
                            } else null
                        }
                        map[name] = ProxyNode(name, np.optString("type"), delay)
                    }
                }
            }
        }

        proxies = map
        groups = list
        if (groupName == null || list.none { it.name == groupName }) {
            groupName = list.firstOrNull { it.name in listOf("节点选择", "PROXY", "Proxy", "代理", "分流") }?.name
                ?: list.firstOrNull { it.name != "GLOBAL" }?.name
                ?: list.firstOrNull()?.name
        }
    }

    private fun parseConnections(json: JSONObject) {
        val array = json.optJSONArray("connections") ?: return
        val parsed = ArrayList<Conn>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val meta = o.optJSONObject("metadata") ?: JSONObject()
            val host = meta.optString("host").ifBlank { meta.optString("destinationIP") }
            val chains = o.optJSONArray("chains")?.let { arr ->
                buildList { for (j in 0 until arr.length()) add(arr.optString(j)) }
            } ?: emptyList()
            val rule = o.optString("rule") + o.optString("rulePayload").let { if (it.isBlank()) "" else " · $it" }
            parsed += Conn(
                id = o.optString("id"),
                host = host,
                proc = meta.optString("process").ifBlank { meta.optString("processPath").substringAfterLast('/') }
                    .ifBlank { "未知进程" },
                proto = meta.optString("network", "tcp").uppercase(Locale.US),
                up = o.optLong("upload"),
                down = o.optLong("download"),
                rule = rule,
                chain = chains.joinToString(" › "),
                dur = durText(o.optString("start")),
            )
        }
        conns = parsed
        connDownTotal = json.optLong("downloadTotal")
        connUpTotal = json.optLong("uploadTotal")
    }

    fun tick() {
        tickCount++
        scope.launch(Dispatchers.IO) {
            if (Core.isLoaded()) {
                runCatching {
                    val now = Core.queryNow()
                    val total = Core.queryTotal()
                    val downMb = now.download / 1048576.0
                    val upMb = now.upload / 1048576.0
                    withContextMain {
                        totalDown = total.download
                        totalUp = total.upload
                        if (connected) {
                            traffic.push(
                                downMb.toFloat().coerceIn(0f, 64f),
                                upMb.toFloat().coerceIn(0f, 64f),
                            )
                        }
                    }
                    if (tickCount % 2 == 0) parseConnections(Core.queryConnections())
                    if (tickCount % 3 == 0) parseProxies(Core.queryProxies())
                    if (tickCount % 5 == 0) {
                        memoryBytes = Core.queryMemory()
                        memoryMetrics = ProcessMemory.sample(memoryBytes)
                    }
                }
            }
        }
    }

    private suspend fun withContextMain(block: () -> Unit) {
        kotlinx.coroutines.withContext(Dispatchers.Main.immediate) { block() }
    }

    fun groupInfo(name: String? = groupName): GroupState? =
        groups.firstOrNull { it.name == name } ?: groups.firstOrNull()

    fun nodesOf(group: GroupState?): List<ProxyNode> {
        val g = group ?: return emptyList()
        return g.all.map { name -> proxies[name] ?: ProxyNode(name, "", null) }
    }

    fun filteredNodes(): List<ProxyNode> {
        val g = groupInfo()
        val q = proxyQuery.trim().lowercase()
        val list = nodesOf(g).filter { it.name.lowercase().contains(q) || it.type.lowercase().contains(q) }
        return if (proxySort == "延迟") list.sortedBy { it.delay ?: Int.MAX_VALUE } else list
    }

    fun currentGroup(): GroupState? {
        for (name in listOf("节点选择", "PROXY", "Proxy", "分流")) {
            groups.firstOrNull { it.name == name }?.let { return it }
        }
        return groups.firstOrNull { it.name != "GLOBAL" } ?: groups.firstOrNull()
    }

    fun currentNode(group: GroupState? = currentGroup()): ProxyNode? {
        val g = group ?: return null
        return proxies[g.now]
    }

    fun protocolOfNode(name: String?): String? {
        val n = name?.let { proxies[it] } ?: return null
        return protocolLabel(n.type)
    }

    fun protocolOfConn(conn: Conn): String {
        val leaf = conn.chain.split(" › ").firstOrNull().orEmpty()
        val node = proxies[leaf]
        return if (node != null) protocolLabel(node.type) else "未知"
    }

    fun filteredConns(): List<Conn> {
        val q = connQuery.trim().lowercase()
        return conns.filter {
            (connFilter == "全部" || it.proto == connFilter) &&
                (it.host + it.proc).lowercase().contains(q)
        }
    }

    fun filteredApps(): List<AppEntry> {
        val q = appQuery.trim().lowercase()
        return apps.filter { it.label.lowercase().contains(q) || it.packageName.contains(q) }
    }

    fun tcpCount(): Int = conns.count { it.proto == "TCP" }
    fun udpCount(): Int = conns.count { it.proto == "UDP" }

    fun connect() {
        AsterVpnService.start(context)
    }

    fun disconnect() {
        AsterVpnService.stop(context)
    }

    fun vpnPrepareIntent(): Intent? = VpnService.prepare(context)

    fun setMode(label: String) {
        val key = when (label) {
            "全局" -> "global"
            "直连" -> "direct"
            else -> "rule"
        }
        updateSettings({ it.copy(mode = key) })
    }

    private fun applyModeOverride() = Unit

    fun selectNode(group: String, name: String) {
        scope.launch(Dispatchers.IO) {
            Core.selectProxy(group, name)
            refreshNow()
        }
    }

    fun testGroup() {
        val g = groupInfo() ?: return
        busy = true
        scope.launch(Dispatchers.IO) {
            try {
                Core.groupDelay(g.name, "https://www.gstatic.com/generate_204", 5000)
                delay(150)
                parseProxies(Core.queryProxies())
            } catch (t: Throwable) {
                coreError = t.message ?: "测速失败"
            } finally {
                busy = false
            }
        }
    }

    fun closeConn(id: String) {
        scope.launch(Dispatchers.IO) {
            Core.closeConnection(id)
            parseConnections(Core.queryConnections())
        }
    }

    fun reloadActiveConfig() {
        val id = activeId ?: return
        busy = true
        scope.launch(Dispatchers.IO) {
            val error = ProfileStore.loadIntoCore(context, id)
            withContextMain {
                busy = false
                if (error != null) {
                    coreError = error
                    dialog = DialogSpec("切换失败", error, "知道了")
                } else {
                    coreError = null
                    applyModeOverride()
                    refreshNow()
                }
            }
        }
    }

    fun updateSettings(transform: (AsterSettings) -> AsterSettings, restartVpn: Boolean = false) {
        val next = transform(settings)
        settings = next
        next.store(context)
        if (restartVpn && connected) {
            disconnect()
            scope.launch {
                delay(600)
                connect()
            }
        } else if (connected) {
            reloadActiveConfig()
        }
    }

    fun activateProfile(id: String) {
        busy = true
        scope.launch {
            val error = kotlinx.coroutines.withContext(Dispatchers.IO) {
                ProfileStore.loadIntoCore(context, id)
            }
            busy = false
            if (error == null) {
                activeId = id
                coreReady = true
                coreError = null
                applyModeOverride()
                refreshNow()
            } else {
                coreError = error
                dialog = DialogSpec("切换失败", error, "知道了")
            }
        }
    }

    fun refreshProfiles() {
        profiles = ProfileStore.list(context)
        activeId = ProfileStore.activeId(context)
    }

    fun importUrl(url: String, name: String) {
        importProgress = "下载中"
        ProfileStore.importUrl(
            context,
            url,
            name,
            onProgress = { action, _, _ ->
                scope.launch { importProgress = action }
            },
            onDone = { error, profile ->
                scope.launch {
                    importProgress = null
                    refreshProfiles()
                    if (error == null && profile != null) {
                        sheet = null
                        activateProfile(profile.id)
                    } else {
                        dialog = DialogSpec("导入失败", error ?: "未知错误", "知道了")
                    }
                }
            },
        )
    }

    fun importFile(uri: android.net.Uri, name: String) {
        ProfileStore.importFile(context, uri, name) { error, profile ->
            scope.launch {
                refreshProfiles()
                if (error == null && profile != null) {
                    sheet = null
                    activateProfile(profile.id)
                } else {
                    dialog = DialogSpec("导入失败", error ?: "未知错误", "知道了")
                }
            }
        }
    }

    fun updateProfile(id: String) {
        importProgress = "更新中"
        ProfileStore.update(context, id) { error, _ ->
            scope.launch {
                importProgress = null
                refreshProfiles()
                if (error == null) {
                    if (activeId == id) reloadActiveConfig()
                } else {
                    dialog = DialogSpec("更新失败", error, "知道了")
                }
            }
        }
    }

    fun deleteProfile(id: String) {
        if (ProfileStore.delete(context, id)) {
            refreshProfiles()
            if (activeId == id) {
                val next = profiles.firstOrNull()
                if (next != null) activateProfile(next.id)
            }
        } else {
            dialog = DialogSpec("无法删除", "至少需要保留一个配置。", "知道了")
        }
    }

    fun toggleApp(packageName: String) {
        val next = settings.apps.toMutableSet()
        if (next.contains(packageName)) next.remove(packageName) else next.add(packageName)
        updateSettings({ it.copy(apps = next) })
    }

    fun reloadApps() {
        scope.launch(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val found = runCatching {
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                    .mapNotNull { it.activityInfo?.applicationInfo }
                    .filter { it.packageName != context.packageName }
                    .distinctBy { it.packageName }
                    .map { info ->
                        AppEntry(info.packageName, pm.getApplicationLabel(info).toString())
                    }
                    .sortedBy { it.label }
            }.getOrDefault(emptyList())
            withContextMain { apps = found }
        }
    }

    fun chooseGroup(name: String) {
        groupName = name
        proxyQuery = ""
    }

    fun restartCore() {
        val wasConnected = connected
        if (wasConnected) disconnect()
        scope.launch {
            delay(if (wasConnected) 900 else 0)
            Core.reset()
            val id = activeId ?: run {
                coreError = "没有可用配置"
                return@launch
            }
            val error = kotlinx.coroutines.withContext(Dispatchers.IO) {
                ProfileStore.loadIntoCore(context, id)
            }
            if (error != null) {
                coreError = error
                return@launch
            }
            coreError = null
            coreReady = true
            applyModeOverride()
            if (wasConnected) {
                delay(300)
                connect()
            }
            refreshNow()
        }
    }
}