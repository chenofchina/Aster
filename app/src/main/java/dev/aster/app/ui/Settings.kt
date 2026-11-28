package dev.aster.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aster.app.BuildConfig
import dev.aster.app.core.Core
import dev.aster.app.data.AsterSettings
import dev.aster.app.data.AsterState
import dev.aster.app.data.DialogSpec
import dev.aster.app.data.Profile
import dev.aster.app.data.SubPage
import dev.aster.app.data.fmtProfileTime
import dev.aster.app.data.fmtSize
import dev.aster.app.theme.LocalAster
import dev.aster.app.theme.AsterMotion
import dev.aster.app.theme.ThemeMode
import java.io.File
import java.util.Locale

@Composable
fun SettingsScreen(state: AsterState, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = state.sub,
        transitionSpec = {
            // Material 3 shared-axis X for hierarchical navigation.
            val forward = targetState != null
            val dir = if (forward) 1 else -1
            (
                slideInHorizontally(
                    animationSpec = tween(280, easing = AsterMotion.emphasizedDecelerate),
                ) { (it / 5) * dir } +
                    fadeIn(tween(220, easing = AsterMotion.emphasizedDecelerate))
                ) togetherWith (
                slideOutHorizontally(
                    animationSpec = tween(220, easing = AsterMotion.emphasizedAccelerate),
                ) { (-it / 5) * dir } +
                    fadeOut(tween(160, easing = AsterMotion.emphasizedAccelerate))
                )
        },
        label = "settingsPages",
    ) { sub ->
        when (sub) {
            null -> SettingsMain(state, modifier)
            SubPage.Dns -> DnsPage(state, modifier)
            SubPage.Apps -> AppsPage(state, modifier)
            SubPage.Res -> ResPage(state, modifier)
            SubPage.Adv -> AdvPage(state, modifier)
        }
    }
}

@Composable
private fun PageColumn(
    modifier: Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
        content = content,
    )
}

@Composable
private fun SettingsMain(state: AsterState, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    PageColumn(modifier) {
        H1("设置")
        H2("基础")
        CardList(count = 2) { index, total ->
            when (index) {
                0 -> Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(rowShape(index, total))
                        .background(c.card)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Text("主题", color = c.t1, style = TextStyle(fontSize = 14.sp))
                    Spacer(Modifier.height(10.dp))
                    Segmented(
                        options = listOf("浅色", "深色", "跟随"),
                        selected = state.theme.label,
                        onSelect = { label ->
                            ThemeMode.entries.firstOrNull { it.label == label }?.let { state.theme = it }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> SwitchRow(
                    index, total, "常驻通知", state.settings.notification,
                    { enabled ->
                        state.updateSettings({ it.copy(notification = enabled) })
                    },
                    sub = "前台服务运行时显示通知",
                )
            }
        }

        H2("网络")
        CardList(count = 4) { index, total ->
            when (index) {
                0 -> SwitchRow(
                    index, total, "允许局域网连接", state.settings.allowLan,
                    { on ->
                        state.updateSettings({ it.copy(allowLan = on) })
                    },
                    sub = "混合端口 7890 绑定 0.0.0.0",
                )
                1 -> SwitchRow(
                    index, total, "IPv6", state.settings.ipv6,
                    { on ->
                        state.updateSettings({ it.copy(ipv6 = on) }, restartVpn = true)
                    },
                    sub = "重新连接后生效",
                )
                2 -> NavRow(
                    index = index,
                    count = total,
                    label = "DNS",
                    value = state.settings.dnsMode,
                    onClick = { state.sub = SubPage.Dns },
                )
                else -> NavRow(
                    index = index,
                    count = total,
                    label = "应用分流",
                    value = if (state.settings.apps.isEmpty()) state.settings.appMode else "${state.settings.appMode} · ${state.settings.apps.size}",
                    onClick = { state.sub = SubPage.Apps },
                )
            }
        }

        H2("其他")
        CardList(count = 3) { index, total ->
            when (index) {
                0 -> NavRow(
                    index, total, "资源与状态", if (state.coreReady) "已加载" else "未加载",
                    onClick = { state.sub = SubPage.Res },
                )
                1 -> NavRow(index, total, "高级设置", state.settings.stack, onClick = { state.sub = SubPage.Adv })
                else -> NavRow(
                    index, total, "关于 Aster", BuildConfig.VERSION_NAME,
                    onClick = {
                        state.dialog = DialogSpec(
                            title = "Aster ${BuildConfig.VERSION_NAME}",
                            message = "基于嵌入式 Mihomo ${state.coreVersion} 内核的 Android 客户端。" +
                                "订阅由 App 下载并由内核校验，流量经 VpnService TUN 转发。",
                            okText = "好的",
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun DnsPage(state: AsterState, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    PageColumn(modifier) {
        BackBar("设置") { state.sub = null }
        H1("DNS")
        Spacer(Modifier.height(12.dp))
        CardList(count = 2) { index, total ->
            when (index) {
                0 -> Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(rowShape(index, total))
                        .background(c.card)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Text("增强模式", color = c.t1, style = TextStyle(fontSize = 14.sp))
                    Spacer(Modifier.height(10.dp))
                    Segmented(
                        options = listOf("fake-ip", "redir-host"),
                        selected = state.settings.dnsMode,
                        onSelect = { mode ->
                            state.updateSettings({ it.copy(dnsMode = mode) })
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> SwitchRow(
                    index, total, "DNS 解析 IPv6", state.settings.ipv6,
                    { on -> state.updateSettings({ it.copy(ipv6 = on) }, restartVpn = true) },
                    sub = "关闭后不再返回 AAAA 记录",
                )
            }
        }
        H2("上游")
        CardList(count = 3) { index, total ->
            val title = when (index) {
                0 -> "223.5.5.5"
                1 -> "119.29.29.29"
                else -> "https://doh.pub/dns-query"
            }
            val sub = when (index) {
                0, 1 -> "默认解析，直连"
                else -> "DoH 加密解析"
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(rowShape(index, total))
                    .background(c.card)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Text(
                    title,
                    color = c.t1,
                    style = TextStyle(fontSize = 14.sp, fontFamily = Mono),
                )
                Sm(sub)
            }
        }
        Sm(
            "订阅自带 dns 配置时以内核中该订阅的设置为准；此处只影响缺省值。",
            Modifier.padding(start = 2.dp, end = 2.dp, top = 10.dp),
        )
    }
}

@Composable
private fun AppsPage(state: AsterState, modifier: Modifier = Modifier) {
    val apps = state.filteredApps()
    PageColumn(modifier) {
        BackBar("设置") { state.sub = null }
        H1("应用分流")
        Spacer(Modifier.height(12.dp))
        Segmented(
            options = listOf("代理选中", "绕过选中"),
            selected = state.settings.appMode,
            onSelect = { mode ->
                state.updateSettings({ it.copy(appMode = mode) }, restartVpn = true)
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Sm(
            "修改后会自动断开并重连 VPN；未选中应用仍走直连。",
            Modifier.padding(start = 2.dp, end = 2.dp, top = 10.dp),
        )
        Spacer(Modifier.height(10.dp))
        SearchField(
            value = state.appQuery,
            onValueChange = { state.appQuery = it },
            placeholder = "搜索应用",
        )
        Spacer(Modifier.height(12.dp))
        if (apps.isEmpty()) {
            val c = LocalAster.current
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Sm("没有匹配的应用")
            }
        } else {
            CardList(count = apps.size) { index, total ->
                val app = apps[index]
                SwitchRow(
                    index = index,
                    count = total,
                    label = app.label,
                    checked = state.settings.apps.contains(app.packageName),
                    onChange = { state.toggleApp(app.packageName) },
                    sub = app.packageName,
                )
            }
        }
    }
}

@Composable
private fun ResPage(state: AsterState, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    PageColumn(modifier) {
        BackBar("设置") { state.sub = null }
        H1("资源与状态")
        Spacer(Modifier.height(12.dp))
        CardList(count = 3) { index, total ->
            val label: String
            val value: String
            when (index) {
                0 -> {
                    label = "内核版本"
                    value = state.coreVersion.ifBlank { "—" }
                }
                1 -> {
                    label = "内核状态"
                    value = when {
                        !state.coreReady -> "未加载"
                        state.connected -> "已连接"
                        else -> "已加载（未连接）"
                    }
                }
                else -> {
                    label = "当前配置"
                    value = state.profiles.firstOrNull { it.id == state.activeId }?.name ?: "—"
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(rowShape(index, total))
                    .background(c.card)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Text(label, color = c.t1, style = TextStyle(fontSize = 14.sp))
                Text(
                    value,
                    color = if (index == 1 && state.coreReady) c.ac else c.t2,
                    style = TextStyle(
                        fontSize = if (index == 1) 15.sp else 13.sp,
                        fontWeight = if (index == 1) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                )
            }
        }

        H2("内存监控")
        val metrics = state.memoryMetrics
        if (metrics == null) {
            Sm("正在采样…")
        } else {
            CardList(count = 10) { index, total ->
                when (index) {
                    0 -> MetricRow(
                        index, total, "进程 RSS", memText(metrics.rssBytes),
                        "Libclash.queryMemory() → /proc/<pid>/statm 第 2 列 × pageSize",
                    )
                    1 -> MetricRow(
                        index, total, "进程 VSS", memText(metrics.vssBytes),
                        "/proc/<pid>/statm 第 1 列（虚拟地址空间）",
                    )
                    2 -> MetricRow(
                        index, total, "进程 PSS", memText(metrics.pssBytes),
                        "Debug.MemoryInfo.totalPss（共享页按比例分摊）",
                    )
                    3 -> MetricRow(
                        index, total, "Java Heap", memText(metrics.javaHeapBytes),
                        "Runtime.totalMemory() - freeMemory()",
                    )
                    4 -> MetricRow(
                        index, total, "Native PSS", memText(metrics.nativePssBytes),
                        "Debug.MemoryInfo.nativePss（含 Go，但不是 Go Heap）",
                    )
                    5 -> MetricRow(
                        index, total, "Go Heap Alloc", "不可用",
                        "Libclash 未暴露 runtime.MemStats", available = false,
                    )
                    6 -> MetricRow(
                        index, total, "Go Heap Inuse", "不可用",
                        "Libclash 未暴露 runtime.MemStats", available = false,
                    )
                    7 -> MetricRow(
                        index, total, "Go Heap Sys", "不可用",
                        "Libclash 未暴露 runtime.MemStats", available = false,
                    )
                    8 -> MetricRow(
                        index, total, "Go Runtime Sys", "不可用",
                        "Libclash 未暴露 runtime.MemStats", available = false,
                    )
                    else -> MetricRow(
                        index, total, "GC 次数", "不可用",
                        "Libclash 未暴露 debug.ReadGCStats", available = false,
                    )
                }
            }
            Sm(
                "RSS/PSS 均为整个 Aster 进程（内核与 Compose UI 同进程），无法只统计 Mihomo；Go Heap/GC 指标不可用，未使用模拟值。",
                Modifier.padding(top = 8.dp),
            )
        }

        H2("规则文件")
        val coreDir = Core.homeDir
        val geoFiles = listOf("geoip.metadb", "geoip.dat", "GeoSite.dat", "GeoLite2-Country.mmdb", "country.mmdb")
        val present = geoFiles.map { it to File(coreDir, it) }.filter { it.second.isFile }
        if (present.isEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .padding(18.dp),
            ) {
                Sm("暂无本地规则文件，内核会在命中规则时按需下载。")
            }
        } else {
            CardList(count = present.size) { index, total ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(rowShape(index, total))
                        .background(c.card)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Text(present[index].first, color = c.t1, style = TextStyle(fontSize = 14.sp))
                    Sm("${present[index].second.length() / 1024} KB")
                }
            }
        }

        H2("操作")
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AsterButton(
                text = if (state.busy) "载入中" else "重新加载当前配置",
                onClick = { state.reloadActiveConfig() },
                style = BtnStyle.Primary,
                enabled = !state.busy && state.activeId != null,
                modifier = Modifier.fillMaxWidth(),
            )
            AsterButton(
                text = "断开全部连接",
                onClick = { Core.closeAllConnections() },
                modifier = Modifier.fillMaxWidth(),
            )
            AsterButton(
                text = "重启内核",
                onClick = {
                    state.dialog = DialogSpec(
                        title = "重启内核？",
                        message = "活动连接会中断，VPN 会重新建立。",
                        okText = "重启",
                        danger = true,
                        onOk = { state.restartCore() },
                    )
                },
                style = BtnStyle.Danger,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.coreError != null) {
            Sm("内核错误：${state.coreError}", Modifier.padding(top = 10.dp), color = c.dg)
        }
    }
}

private fun memText(bytes: Long): String {
    if (bytes <= 0) return "—"
    val mib = bytes / 1048576.0
    return if (mib >= 1024.0) {
        String.format(Locale.US, "%.2f GiB", mib / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MiB", mib)
    }
}

@Composable
private fun MetricRow(
    index: Int,
    total: Int,
    label: String,
    value: String,
    sub: String,
    available: Boolean = true,
) {
    val c = LocalAster.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(rowShape(index, total))
            .background(c.card)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = c.t1, style = TextStyle(fontSize = 14.sp))
            Spacer(Modifier.weight(1f))
            Text(
                value,
                color = if (available) c.t1 else c.t2,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            )
        }
        Sm(sub, Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun AdvPage(state: AsterState, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    val uaPresets = listOf(
        "MihomoParty" to "clash.meta",
        "Clash" to "Clash/2.0.0",
        "Mihomo" to "Mihomo/1.14.0",
        "Clash Verge" to "clash-verge/v2.3.2",
        "Chrome" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36",
    )
    val uaLabel = uaPresets.firstOrNull { it.second == state.settings.subscriptionUa }?.first
        ?: "MihomoParty"
    PageColumn(modifier) {
        BackBar("设置") { state.sub = null }
        H1("高级设置")
        Spacer(Modifier.height(12.dp))
        CardList(count = 3) { index, total ->
            when (index) {
                0 -> Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(rowShape(index, total))
                        .background(c.card)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Text("日志级别", color = c.t1, style = TextStyle(fontSize = 14.sp))
                    Spacer(Modifier.height(10.dp))
                    Segmented(
                        options = listOf("info", "warning", "error"),
                        selected = if (state.settings.logLevel == "warn") "warning" else state.settings.logLevel,
                        onSelect = { level ->
                            state.updateSettings({ it.copy(logLevel = level) })
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                1 -> Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(rowShape(index, total))
                        .background(c.card)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Text("TUN 协议栈", color = c.t1, style = TextStyle(fontSize = 14.sp))
                    Spacer(Modifier.height(10.dp))
                    Segmented(
                        options = listOf("system", "mixed", "gvisor"),
                        selected = state.settings.stack,
                        onSelect = { stack ->
                            state.updateSettings({ it.copy(stack = stack) }, restartVpn = true)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Sm("修改后自动重连", Modifier.padding(top = 6.dp))
                }
                else -> Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(rowShape(index, total))
                        .background(c.card)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Text("订阅 User-Agent", color = c.t1, style = TextStyle(fontSize = 14.sp))
                    Spacer(Modifier.height(10.dp))
                    Segmented(
                        options = uaPresets.map { it.first },
                        selected = uaLabel,
                        onSelect = { label ->
                            uaPresets.firstOrNull { it.first == label }?.let { preset ->
                                state.updateSettings({ it.copy(subscriptionUa = preset.second) })
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Sm("部分机场按 UA 返回不同内容；改完在下次导入/更新时生效。", Modifier.padding(top = 6.dp))
                }
            }
        }

        AsterButton(
            text = "重启内核",
            onClick = {
                state.dialog = DialogSpec(
                    title = "重启内核？",
                    message = "活动连接会被中断，当前配置会重新加载。",
                    okText = "重启",
                    danger = true,
                    onOk = { state.restartCore() },
                )
            },
            style = BtnStyle.Danger,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        )
    }
}