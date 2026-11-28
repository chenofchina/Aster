package dev.aster.app.core

import org.yaml.snakeyaml.Yaml
import java.util.Base64

/**
 * Port of FlyClash's `subscription_content.rs` (src-tauri).
 *
 * Rules kept identical on purpose:
 * - mapping configs are preserved verbatim (partial/rule-only/DNS-only configs are valid)
 * - single `content`/`config`/`data` wrappers are unwrapped (up to 3 levels)
 * - error-only mappings are rejected
 * - sing-box `outbounds` without `proxies` is rejected
 * - YAML sequences and `scheme://` lists are converted into a Mihomo config
 * - base64 (standard/url-safe, padded or not) is decoded up to 2 levels
 * - HTML landing pages are rejected early
 */
object SubscriptionContent {
    fun normalize(input: String): String = normalizeInner(input, 0)

    private fun normalizeInner(raw: String, depth: Int): String {
        val input = raw.trim().trimStart('\uFEFF').trim()
        if (input.isEmpty()) throw SubscriptionFetcher.FetchException("配置内容为空")

        if (depth < 3 && input.startsWith("```")) {
            val body = input.substringAfter('\n', "").trimEnd()
            if (body.endsWith("```")) {
                return normalizeInner(body.dropLast(3), depth + 1)
            }
        }

        val prefix = input.take(256).lowercase()
        if (prefix.contains("<!doctype html") || prefix.contains("<html") || prefix.startsWith("<head")) {
            throw SubscriptionFetcher.FetchException(
                "订阅返回了网页或验证页面，请检查订阅链接与 User-Agent",
            )
        }

        // Shadowrocket/Surge `.conf` handed out as a "小火箭配置".
        NodeConverter.convertSurge(input)?.let { return it }

        // Real Mihomo configs can use YAML features SnakeYAML rejects (duplicate
        // keys, tabs, anchors). If the top level already looks like a Clash
        // config, hand it to the core verbatim instead of trying node links.
        if (looksLikeClashConfig(input)) return input

        val yaml = runCatching { Yaml().load<Any?>(input) }.getOrNull()
        when (yaml) {
            is Map<*, *> -> {
                if (depth < 3 && yaml.size == 1) {
                    for (field in listOf("content", "config", "data")) {
                        val value = yaml[field] ?: continue
                        val nested = when (value) {
                            is String -> value
                            is Map<*, *>, is List<*> -> runCatching { Yaml().dump(value) }.getOrNull()
                            else -> null
                        }
                        if (nested != null) return normalizeInner(nested, depth + 1)
                    }
                }
                val errorKeys = listOf("error", "message", "msg", "code", "status", "success", "detail", "data")
                val keys = yaml.keys
                if (keys.isNotEmpty() && keys.all { key -> key is String && key in errorKeys }) {
                    throw SubscriptionFetcher.FetchException("服务器返回了错误信息而非配置，请检查订阅状态")
                }
                if (yaml.containsKey("outbounds") && !yaml.containsKey("proxies")) {
                    throw SubscriptionFetcher.FetchException(
                        "这是其他内核的配置格式，请导出 Clash/Mihomo 配置或节点链接后导入",
                    )
                }
                return input
            }
            is List<*> -> return NodeConverter.convertImportNodes(input)
            is String -> {
                if (depth < 3 && yaml != input &&
                    (input.startsWith("\"") || input.startsWith("'"))
                ) {
                    return normalizeInner(yaml, depth + 1)
                }
            }
        }

        if (input.lineSequence().any { line -> line.trim().contains("://") }) {
            return NodeConverter.convertImportNodes(input)
        }
        if (depth < 2) {
            decodeSubscription(input)?.let { return normalizeInner(it, depth + 1) }
        }
        throw SubscriptionFetcher.FetchException(
            "配置格式未识别，请粘贴 YAML/JSON 配置、节点链接列表或 Base64 订阅",
        )
    }

    private fun looksLikeClashConfig(input: String): Boolean {
        val keys = listOf(
            "proxies:", "proxy-groups:", "proxy-providers:", "rule-providers:",
            "rules:", "port:", "mixed-port:", "socks-port:", "dns:", "tun:",
            "mode:", "log-level:", "external-controller:",
        )
        var hits = 0
        for (line in input.lineSequence().take(300)) {
            if (line.isBlank() || line.startsWith("#")) continue
            if (keys.any { line.startsWith(it) }) {
                hits++
                if (hits >= 2) return true
            }
        }
        return false
    }

    private fun decodeSubscription(input: String): String? {
        val compact = input.filterNot { it.isWhitespace() }
        if (compact.isEmpty() || compact.length > 24 * 1024 * 1024) return null
        var padded = compact.replace('-', '+').replace('_', '/')
        while (padded.length % 4 != 0) padded += "="
        return runCatching {
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
        }.getOrNull()
    }
}