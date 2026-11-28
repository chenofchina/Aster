package dev.aster.app.core

import android.content.Context
import dev.aster.app.data.AsterSettings
import org.yaml.snakeyaml.Yaml
import java.io.File

/** Patches a downloaded Clash/Mihomo profile into the runtime configuration. */
object ConfigBuilder {
    private const val MIXED_PORT = 7890

    private fun loadYaml(text: String): MutableMap<String, Any?> {
        val loaded = Yaml().load<Any?>(text)
        @Suppress("UNCHECKED_CAST")
        return when (loaded) {
            null -> mutableMapOf()
            is MutableMap<*, *> -> loaded as MutableMap<String, Any?>
            else -> throw IllegalArgumentException("配置文件顶层不是 YAML 映射")
        }
    }

    fun countProxies(text: String): Int {
        val direct = countListItems(text, "proxies")
        val providers = countMapItems(text, "proxy-providers")
        return direct + providers
    }

    /**
     * Text-level patch. Real airport YAML (494 KB / 728 KB) can trip SnakeYAML
     * with IndexOutOfBoundsException; the core's Go YAML parser is fine with
     * them, so only rewrite the top-level keys we must control.
     */
    fun patch(source: String, settings: AsterSettings): String {
        val managed = setOf(
            "port", "socks-port", "redir-port", "tproxy-port", "mixed-port",
            "external-controller", "external-ui", "allow-lan", "bind-address",
            "mode", "log-level", "ipv6", "unified-delay", "tcp-concurrent",
            "find-process-mode", "tun", "profile",
        )
        val stripped = stripTopLevel(source, managed).trimEnd()
        val out = StringBuilder(stripped).append('\n')
        out.append("mixed-port: ").append(MIXED_PORT).append('\n')
        out.append("allow-lan: ").append(settings.allowLan).append('\n')
        out.append("bind-address: ").append(if (settings.allowLan) "0.0.0.0" else "127.0.0.1").append('\n')
        out.append("mode: ").append(settings.mode).append('\n')
        out.append("log-level: ").append(normalizeLogLevel(settings.logLevel)).append('\n')
        out.append("ipv6: ").append(settings.ipv6).append('\n')
        out.append("unified-delay: true\n")
        out.append("tcp-concurrent: true\n")
        out.append("find-process-mode: strict\n")
        out.append("tun:\n  enable: false\n")
        out.append("profile:\n  store-selected: true\n  store-fake-ip: true\n")
        if (!hasTopLevelKey(stripped, "dns")) {
            out.append("dns:\n")
            out.append("  enable: true\n")
            out.append("  ipv6: ").append(settings.ipv6).append('\n')
            out.append("  enhanced-mode: ").append(settings.dnsMode).append('\n')
            out.append("  fake-ip-range: 198.18.0.1/16\n")
            out.append("  default-nameserver: [223.5.5.5, 119.29.29.29]\n")
            out.append("  nameserver: [223.5.5.5, 119.29.29.29, https://doh.pub/dns-query]\n")
            out.append("  fallback: [https://1.1.1.1/dns-query, https://dns.google/dns-query]\n")
        }
        return out.toString()
    }

    private fun normalizeLogLevel(value: String): String = when (value.lowercase()) {
        "warn" -> "warning"
        "info", "warning", "error", "debug", "silent" -> value.lowercase()
        else -> "info"
    }

    private fun stripTopLevel(source: String, keys: Set<String>): String {
        val out = StringBuilder(source.length)
        var skipping = false
        for (line in source.lineSequence()) {
            if (line.trim() == "...") continue
            val key = topLevelKey(line)
            if (key != null) {
                skipping = key in keys
                if (skipping) continue
            } else if (skipping) {
                if (line.isBlank() || line.startsWith(" ") || line.startsWith("\t")) continue
                skipping = false
            }
            out.append(line).append('\n')
        }
        return out.toString()
    }

    private fun topLevelKey(line: String): String? {
        if (line.isEmpty() || line[0] == ' ' || line[0] == '\t' || line[0] == '#') return null
        if (line.startsWith("---")) return null
        val colon = line.indexOf(':')
        if (colon <= 0) return null
        val key = line.substring(0, colon).trim()
        return key.takeIf { it.matches(Regex("[A-Za-z0-9_\\-]+")) }
    }

    private fun hasTopLevelKey(source: String, key: String): Boolean =
        source.lineSequence().any { topLevelKey(it) == key }

    private fun countListItems(source: String, key: String): Int {
        var inBlock = false
        var count = 0
        for (line in source.lineSequence()) {
            val top = topLevelKey(line)
            if (top != null) {
                inBlock = top == key
                continue
            }
            if (inBlock && line.trimStart().startsWith("- ")) count++
        }
        return count
    }

    private fun countMapItems(source: String, key: String): Int {
        var inBlock = false
        var count = 0
        for (line in source.lineSequence()) {
            val top = topLevelKey(line)
            if (top != null) {
                inBlock = top == key
                continue
            }
            if (inBlock && line.startsWith("  ") && !line.startsWith("    ")) {
                val trimmed = line.trimStart()
                if (!trimmed.startsWith("#") && trimmed.contains(':')) count++
            }
        }
        return count
    }

    /**
 * Rewrites relative provider paths to absolute paths under [baseDir], so the
 * core keeps using prefetched provider files regardless of its working directory.
 */
    fun absolutizeProviders(source: String, baseDir: File): String {
        val root = runCatching { loadYaml(source) }.getOrNull() ?: return source
        listOf("proxy-providers", "rule-providers").forEach { kind ->
            val providers = root[kind] as? MutableMap<*, *> ?: return@forEach
            providers.values.forEach { value ->
                val map = value as? MutableMap<*, *> ?: return@forEach
                val path = (map["path"] as? String)?.trim().orEmpty()
                if (path.isBlank() || path.startsWith("/") || path.contains("://")) return@forEach
                val target = File(baseDir, path.removePrefix("./"))
                if (target.isFile) {
                    @Suppress("UNCHECKED_CAST")
                    (map as MutableMap<String, Any?>)["path"] = target.absolutePath
                }
            }
        }
        return runCatching { Yaml().dump(root) }.getOrDefault(source)
    }

    private val defaultFakeIpFilter = listOf(
        "+.stun.*.*",
        "+.stun.*.*.*",
        "+.stun.*.*.*.*",
        "lens.l.google.com",
        "*.n.n.srv.nintendo.net",
        "+.stun.playstation.net",
        "xbox.*.*.microsoft.com",
        "*.*.xboxlive.com",
        "*.msftncsi.com",
        "*.msftconnecttest.com",
        "*.mcdn.bilivideo.cn",
        "WORKGROUP",
    )

    fun ensureDefaultProfile(context: Context): String? {
        val yaml = """
            mixed-port: 7890
            mode: rule
            log-level: info
            ipv6: true
            dns:
              enable: true
              ipv6: true
              enhanced-mode: fake-ip
              fake-ip-range: 198.18.0.1/16
              default-nameserver: [223.5.5.5, 119.29.29.29]
              nameserver: [223.5.5.5, 119.29.29.29, https://doh.pub/dns-query]
              fallback: [https://1.1.1.1/dns-query, https://dns.google/dns-query]
            tun:
              enable: false
            proxies: []
            rules:
              - MATCH,DIRECT
        """.trimIndent()
        return yaml
    }
}