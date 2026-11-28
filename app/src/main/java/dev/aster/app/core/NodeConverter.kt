package dev.aster.app.core

import org.json.JSONObject
import org.yaml.snakeyaml.Yaml
import java.util.Base64

/**
 * Port of FlyClash's node-link converter (src-tauri/src/converter.rs).
 * Supported share links: ss, vmess, trojan, vless, hysteria2/hy2, tuic.
 * Output is a runnable Mihomo config with Proxy/Auto groups, matching FlyClash.
 */
object NodeConverter {
    private val reservedNames = setOf("Proxy", "Auto", "DIRECT", "REJECT", "GLOBAL")

    fun convertImportNodes(input: String): String {
        val yaml = runCatching { Yaml().load<Any?>(input) }.getOrNull()
        val proxies: MutableList<MutableMap<String, Any?>> = if (yaml is List<*>) {
            yaml.mapNotNull { item ->
                when (item) {
                    is String -> parseLine(item)
                    is Map<*, *> -> {
                        @Suppress("UNCHECKED_CAST")
                        val map = (item as? MutableMap<String, Any?>)
                            ?: LinkedHashMap(item.mapKeys { it.key.toString() }.mapValues { it.value })
                        map.takeIf { it["type"] is String }
                    }
                    else -> null
                }
            }.toMutableList()
        } else {
            input.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith(";") }
                .mapNotNull { line -> parseLine(line) }
                .toMutableList()
        }
        if (proxies.isEmpty()) {
            val first = input.lines().firstOrNull { it.isNotBlank() }?.take(80).orEmpty()
            throw SubscriptionFetcher.FetchException("未找到可导入的节点（首行：$first）")
        }

        val names = reservedNames.toMutableSet()
        proxies.forEachIndexed { index, proxy ->
            if (proxy["type"] !is String) {
                throw SubscriptionFetcher.FetchException("第 ${index + 1} 个节点缺少类型或不是节点对象")
            }
            val base = (proxy["name"] as? String)?.takeIf { it.trim().isNotEmpty() }
                ?: "Node ${index + 1}"
            var name = base
            var suffix = 2
            while (!names.add(name)) {
                name = "$base $suffix"
                suffix++
            }
            proxy["name"] = name
        }
        return buildConfig(proxies)
    }

    /**
     * Shadowrocket / Surge-style `.conf` with a `[Proxy]` section, e.g.
     * `HK = ss, 1.2.3.4, 443, encrypt-method=aes-256-gcm, password=x, obfs=http`.
     * Airports that hand out "小火箭配置" instead of Clash YAML hit this path.
     */
    fun convertSurge(input: String): String? {
        val lines = input.lines()
        val start = lines.indexOfFirst { it.trim().equals("[Proxy]", ignoreCase = true) }
        if (start < 0) return null
        val proxies = mutableListOf<MutableMap<String, Any?>>()
        var index = start + 1
        while (index < lines.size) {
            val raw = lines[index].trim()
            if (raw.startsWith("[") && raw.endsWith("]")) break
            if (raw.isNotEmpty() && !raw.startsWith("#") && !raw.startsWith(";")) {
                surgeProxy(raw)?.let { proxies.add(it) }
            }
            index++
        }
        if (proxies.isEmpty()) return null
        val names = reservedNames.toMutableSet()
        proxies.forEachIndexed { i, proxy ->
            val base = (proxy["name"] as? String)?.takeIf { it.isNotBlank() } ?: "Node ${i + 1}"
            var name = base
            var suffix = 2
            while (!names.add(name)) {
                name = "$base $suffix"
                suffix++
            }
            proxy["name"] = name
        }
        return buildConfig(proxies)
    }

    private fun surgeProxy(raw: String): MutableMap<String, Any?>? {
        val eq = raw.indexOf('=')
        if (eq <= 0) return null
        val name = raw.substring(0, eq).trim()
        val body = raw.substring(eq + 1).trim()
        val parts = body.split(',').map { it.trim() }
        if (parts.size < 3) return null
        val type = parts[0].lowercase()
        val server = parts[1]
        val port = parts[2].toIntOrNull() ?: return null
        val options = linkedMapOf<String, String>()
        parts.drop(3).forEach { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@forEach
            options[part.substring(0, idx).trim().lowercase()] = part.substring(idx + 1).trim()
        }
        fun opt(key: String): String? = options[key]?.takeIf { it.isNotBlank() }
        fun bool(key: String): Boolean = opt(key)?.lowercase() in listOf("true", "1", "yes")

        return when (type) {
            "ss" -> {
                val cipher = opt("encrypt-method") ?: return null
                val password = opt("password") ?: return null
                val proxy = linkedMapOf<String, Any?>(
                    "name" to name,
                    "type" to "ss",
                    "server" to server,
                    "port" to port,
                    "cipher" to cipher,
                    "password" to password,
                )
                val obfs = opt("obfs")?.lowercase()
                if (obfs != null && obfs != "none") {
                    proxy["plugin"] = "obfs"
                    val opts = linkedMapOf<String, Any?>("mode" to obfs)
                    opt("obfs-host")?.let { opts["host"] = it }
                    proxy["plugin-opts"] = opts
                }
                proxy
            }
            "vmess" -> {
                val uuid = opt("username") ?: opt("uuid") ?: return null
                val proxy = linkedMapOf<String, Any?>(
                    "name" to name,
                    "type" to "vmess",
                    "server" to server,
                    "port" to port,
                    "uuid" to uuid,
                    "alterId" to (opt("alterid")?.toIntOrNull() ?: 0),
                    "cipher" to (opt("encrypt-method") ?: "auto"),
                    "network" to if (bool("ws")) "ws" else "tcp",
                )
                if (bool("tls")) {
                    proxy["tls"] = true
                    opt("sni")?.let { proxy["servername"] = it }
                }
                if (bool("ws")) {
                    val headers = linkedMapOf<String, Any?>()
                    opt("ws-headers")?.let { header ->
                        header.split('|', ',').forEach { pair ->
                            val idx = pair.indexOf(':')
                            if (idx > 0) headers[pair.substring(0, idx).trim()] = pair.substring(idx + 1).trim()
                        }
                    }
                    proxy["ws-opts"] = linkedMapOf<String, Any?>(
                        "path" to (opt("ws-path") ?: "/"),
                        "headers" to headers,
                    )
                }
                proxy
            }
            "trojan" -> {
                val password = opt("password") ?: return null
                val proxy = linkedMapOf<String, Any?>(
                    "name" to name,
                    "type" to "trojan",
                    "server" to server,
                    "port" to port,
                    "password" to password,
                )
                opt("sni")?.let { proxy["sni"] = it }
                if (bool("skip-cert-verify")) proxy["skip-cert-verify"] = true
                proxy
            }
            "anytls" -> {
                val password = opt("password") ?: opt("username") ?: return null
                val proxy = linkedMapOf<String, Any?>(
                    "name" to name,
                    "type" to "anytls",
                    "server" to server,
                    "port" to port,
                    "password" to password,
                    "udp" to true,
                )
                opt("sni")?.let { proxy["sni"] = it }
                if (bool("skip-cert-verify")) proxy["skip-cert-verify"] = true
                proxy
            }
            "http", "socks5", "socks" -> {
                val proxy = linkedMapOf<String, Any?>(
                    "name" to name,
                    "type" to if (type.startsWith("socks")) "socks5" else "http",
                    "server" to server,
                    "port" to port,
                )
                opt("username")?.let { proxy["username"] = it }
                opt("password")?.let { proxy["password"] = it }
                if (bool("tls")) proxy["tls"] = true
                proxy
            }
            "snell" -> {
                val psk = opt("psk") ?: return null
                linkedMapOf<String, Any?>(
                    "name" to name,
                    "type" to "snell",
                    "server" to server,
                    "port" to port,
                    "psk" to psk,
                    "version" to (opt("version")?.toIntOrNull() ?: 4),
                )
            }
            else -> null
        }
    }

    private fun buildConfig(proxies: List<MutableMap<String, Any?>>): String {
        val names = proxies.mapNotNull { it["name"] as? String }
        val selectNames = mutableListOf<Any?>("Auto", "DIRECT")
        selectNames.addAll(names)
        val config = linkedMapOf<String, Any?>(
            "mixed-port" to 7890,
            "allow-lan" to false,
            "mode" to "rule",
            "log-level" to "info",
            "dns" to linkedMapOf<String, Any?>(
                "enable" to true,
                "enhanced-mode" to "fake-ip",
                "fake-ip-range" to "198.18.0.1/16",
                "nameserver" to listOf("https://doh.pub/dns-query", "https://dns.alidns.com/dns-query"),
            ),
            "proxies" to proxies,
            "proxy-groups" to listOf(
                linkedMapOf<String, Any?>(
                    "name" to "Proxy",
                    "type" to "select",
                    "proxies" to selectNames,
                ),
                linkedMapOf<String, Any?>(
                    "name" to "Auto",
                    "type" to "url-test",
                    "proxies" to names,
                    "url" to "http://www.gstatic.com/generate_204",
                    "interval" to 300,
                ),
            ),
            "rules" to listOf("MATCH,Proxy"),
        )
        return Yaml().dump(config)
    }

    private fun parseLine(lineRaw: String): MutableMap<String, Any?>? {
        val line = lineRaw.trim()
        val split = line.split("://", limit = 2)
        if (split.size != 2) return null
        val scheme = split[0].lowercase()
        val normalized = "$scheme://${split[1]}"
        return when (scheme) {
            "ss" -> parseSs(normalized)
            "ssr" -> parseSsr(normalized)
            "vmess" -> parseVmess(normalized)
            "trojan" -> parseTrojan(normalized)
            "vless" -> parseVless(normalized)
            "hysteria2", "hy2" -> parseHysteria2(normalized, scheme)
            "hysteria" -> parseHysteria(normalized)
            "tuic" -> parseTuic(normalized)
            "anytls" -> parseAnyTls(normalized)
            "socks5", "socks" -> parseSocksOrHttp(normalized, scheme, tls = false)
            "http" -> parseSocksOrHttp(normalized, scheme, tls = false)
            "https" -> parseSocksOrHttp(normalized, scheme, tls = true)
            else -> null
        }
    }

    private fun parseSs(line: String): MutableMap<String, Any?>? {
        val (bodyRaw, query, name) = splitUri(line, "ss://") ?: return null
        val body = if (bodyRaw.contains('@')) bodyRaw else decodeB64(bodyRaw) ?: return null
        val (userInfo, host, port) = splitUserHostPort(body) ?: return null
        val decodedUser = decodeB64(userInfo) ?: userInfo
        val separator = decodedUser.indexOf(':')
        if (separator < 0) return null
        val cipher = decodedUser.substring(0, separator)
        val password = decodedUser.substring(separator + 1)
        val proxy = linkedMapOf<String, Any?>(
            "name" to name.ifEmpty { "$host:$port" },
            "type" to "ss",
            "server" to host,
            "port" to port,
            "cipher" to cipher,
            "password" to password,
        )
        val rawPlugin = query["plugin"]?.takeIf { it.isNotBlank() }
        if (rawPlugin != null) {
            val parts = rawPlugin.split(';')
            val pluginName = when (parts.firstOrNull()?.trim()) {
                "obfs-local", "simple-obfs" -> "obfs"
                else -> parts.firstOrNull()?.trim().orEmpty()
            }
            val opts = linkedMapOf<String, Any?>()
            parts.drop(1).forEach { part ->
                val idx = part.indexOf('=')
                if (idx < 0) return@forEach
                val key = when (part.substring(0, idx).trim()) {
                    "obfs" -> "mode"
                    "obfs-host" -> "host"
                    else -> part.substring(0, idx).trim()
                }
                opts[key] = part.substring(idx + 1).trim()
            }
            proxy["plugin"] = pluginName
            if (opts.isNotEmpty()) proxy["plugin-opts"] = opts
        }
        insertBool(proxy, "udp-over-tcp", query, "uot")
        return proxy
    }

    private fun parseVmess(line: String): MutableMap<String, Any?>? {
        val encoded = line.removePrefix("vmess://")
        val decoded = decodeB64(encoded) ?: return null
        val json = runCatching { JSONObject(decoded) }.getOrNull() ?: return null
        val server = json.optString("add").takeIf { it.isNotBlank() } ?: return null
        val port = when (val value = json.opt("port")) {
            is Number -> value.toInt()
            is String -> value.toIntOrNull() ?: 443
            else -> 443
        }
        val name = json.optString("ps").takeIf { it.isNotBlank() } ?: server
        val network = json.optString("net").ifBlank { "tcp" }
        val tls = json.optString("tls") == "tls"
        val proxy = linkedMapOf<String, Any?>(
            "name" to name,
            "type" to "vmess",
            "server" to server,
            "port" to port,
            "uuid" to (json.opt("id") ?: ""),
            "alterId" to (json.opt("aid") ?: 0),
            "cipher" to (json.opt("scy") ?: "auto"),
            "network" to network,
        )
        if (tls) {
            proxy["tls"] = true
            val sni = json.optString("sni").ifBlank { json.optString("host") }
            if (sni.isNotBlank()) proxy["servername"] = sni
        }
        if (network == "ws") {
            val headers = linkedMapOf<String, Any?>()
            json.optString("host").takeIf { it.isNotBlank() }?.let { headers["Host"] = it }
            proxy["ws-opts"] = linkedMapOf<String, Any?>(
                "path" to json.optString("path").ifBlank { "/" },
                "headers" to headers,
            )
        } else if (network == "grpc") {
            proxy["grpc-opts"] = linkedMapOf<String, Any?>(
                "grpc-service-name" to json.optString("path"),
            )
        }
        return proxy
    }

    private fun parseTrojan(line: String): MutableMap<String, Any?>? {
        val (body, query, name) = splitUri(line, "trojan://") ?: return null
        val (password, server, port) = splitUserHostPort(body) ?: return null
        val proxy = linkedMapOf<String, Any?>(
            "name" to name.ifEmpty { "$server:$port" },
            "type" to "trojan",
            "server" to server,
            "port" to port,
            "password" to password,
        )
        insertString(proxy, "sni", query["sni"] ?: query["peer"])
        insertString(proxy, "network", query["type"])
        insertBool(proxy, "skip-cert-verify", query, "allowInsecure")
        insertBool(proxy, "skip-cert-verify", query, "insecure")
        if (query["type"] == "ws") {
            proxy["ws-opts"] = linkedMapOf<String, Any?>(
                "path" to (query["path"] ?: "/"),
                "headers" to linkedMapOf<String, Any?>("Host" to (query["host"] ?: "")),
            )
        } else if (query["type"] == "grpc") {
            proxy["grpc-opts"] = linkedMapOf<String, Any?>(
                "grpc-service-name" to (query["serviceName"] ?: ""),
            )
        }
        return proxy
    }

    private fun parseVless(line: String): MutableMap<String, Any?>? {
        val (body, query, name) = splitUri(line, "vless://") ?: return null
        val (uuid, server, port) = splitUserHostPort(body) ?: return null
        val network = query["type"] ?: "tcp"
        val tls = query["security"] == "tls" || query["security"] == "reality"
        val proxy = linkedMapOf<String, Any?>(
            "name" to name.ifEmpty { "$server:$port" },
            "type" to "vless",
            "server" to server,
            "port" to port,
            "uuid" to uuid,
            "network" to network,
        )
        if (tls) proxy["tls"] = true
        insertString(proxy, "servername", query["sni"])
        insertString(proxy, "flow", query["flow"])
        insertString(proxy, "client-fingerprint", query["fp"])
        val publicKey = query["pbk"]?.takeIf { it.isNotBlank() }
        val shortId = query["sid"]?.takeIf { it.isNotBlank() }
        if (publicKey != null || shortId != null) {
            val reality = linkedMapOf<String, Any?>()
            if (publicKey != null) reality["public-key"] = publicKey
            if (shortId != null) reality["short-id"] = shortId
            proxy["reality-opts"] = reality
        }
        insertBool(proxy, "skip-cert-verify", query, "allowInsecure")
        if (network == "ws") {
            proxy["ws-opts"] = linkedMapOf<String, Any?>(
                "path" to (query["path"] ?: "/"),
                "headers" to linkedMapOf<String, Any?>("Host" to (query["host"] ?: "")),
            )
        } else if (network == "grpc") {
            proxy["grpc-opts"] = linkedMapOf<String, Any?>(
                "grpc-service-name" to (query["serviceName"] ?: ""),
            )
        }
        return proxy
    }

    private fun parseHysteria2(line: String, scheme: String): MutableMap<String, Any?>? {
        val (body, query, name) = splitUri(line, "$scheme://") ?: return null
        val (password, server, port) = splitUserHostPort(body) ?: return null
        val proxy = linkedMapOf<String, Any?>(
            "name" to name.ifEmpty { "$server:$port" },
            "type" to "hysteria2",
            "server" to server,
            "port" to port,
            "password" to password,
        )
        insertString(proxy, "sni", query["sni"])
        insertString(proxy, "obfs", query["obfs"])
        insertString(proxy, "obfs-password", query["obfs-password"])
        insertBool(proxy, "skip-cert-verify", query, "insecure")
        return proxy
    }

    private fun parseTuic(line: String): MutableMap<String, Any?>? {
        val (body, query, name) = splitUri(line, "tuic://") ?: return null
        val (user, server, port) = splitUserHostPort(body) ?: return null
        val separator = user.indexOf(':')
        if (separator < 0) return null
        val proxy = linkedMapOf<String, Any?>(
            "name" to name.ifEmpty { "$server:$port" },
            "type" to "tuic",
            "server" to server,
            "port" to port,
            "uuid" to user.substring(0, separator),
            "password" to user.substring(separator + 1),
        )
        insertString(proxy, "sni", query["sni"])
        insertString(proxy, "congestion-controller", query["congestion_control"] ?: query["congestion-controller"])
        insertBool(proxy, "skip-cert-verify", query, "allowInsecure")
        return proxy
    }

    private fun parseAnyTls(line: String): MutableMap<String, Any?>? {
        val (body, query, name) = splitUri(line, "anytls://") ?: return null
        val (password, server, port) = splitUserHostPort(body) ?: return null
        val proxy = linkedMapOf<String, Any?>(
            "name" to name.ifEmpty { "$server:$port" },
            "type" to "anytls",
            "server" to server,
            "port" to port,
            "password" to password,
            "udp" to true,
        )
        insertString(proxy, "sni", query["sni"])
        insertString(proxy, "client-fingerprint", query["fp"] ?: query["fingerprint"])
        insertBool(proxy, "skip-cert-verify", query, "insecure")
        insertBool(proxy, "skip-cert-verify", query, "allowInsecure")
        return proxy
    }

    private fun parseSsr(line: String): MutableMap<String, Any?>? {
        val encoded = line.removePrefix("ssr://")
        val decoded = decodeB64(encoded) ?: return null
        val main = decoded.substringBefore("/?", decoded)
        val queryPart = decoded.substringAfter("/?", "")
        val parts = main.split(":", limit = 6)
        if (parts.size < 6) return null
        val server = parts[0].ifBlank { return null }
        val port = parts[1].toIntOrNull() ?: return null
        val protocol = parts[2]
        val method = parts[3]
        val obfs = parts[4]
        val password = decodeB64(parts[5]) ?: parts[5]
        val query = parseQuery(queryPart)
        fun param(key: String): String? = query[key]?.let { decodeB64(it) ?: it }?.takeIf { it.isNotBlank() }
        return linkedMapOf<String, Any?>(
            "name" to (param("remarks") ?: "$server:$port"),
            "type" to "ssr",
            "server" to server,
            "port" to port,
            "cipher" to method,
            "password" to password,
            "protocol" to protocol,
            "obfs" to obfs,
            "protocol-param" to (param("protoparam") ?: ""),
            "obfs-param" to (param("obfsparam") ?: ""),
            "udp" to true,
        )
    }

    private fun parseHysteria(line: String): MutableMap<String, Any?>? {
        val (body, query, name) = splitUri(line, "hysteria://") ?: return null
        val (server, port) = splitHostPort(body)?.let { it.first to it.second } ?: return null
        val proxy = linkedMapOf<String, Any?>(
            "name" to name.ifEmpty { "$server:$port" },
            "type" to "hysteria",
            "server" to server,
            "port" to port,
        )
        insertString(proxy, "auth", query["auth"])
        insertString(proxy, "sni", query["peer"] ?: query["sni"])
        insertString(proxy, "up", query["upmbps"])
        insertString(proxy, "down", query["downmbps"])
        insertBool(proxy, "skip-cert-verify", query, "insecure")
        return proxy
    }

    private fun parseSocksOrHttp(
        line: String,
        scheme: String,
        tls: Boolean,
    ): MutableMap<String, Any?>? {
        val (body, _, name) = splitUri(line, "$scheme://") ?: return null
        val (user, server, port) = splitUserHostPort(body) ?: return null
        val separator = user.indexOf(':')
        val username = if (separator >= 0) user.substring(0, separator) else user
        val password = if (separator >= 0) user.substring(separator + 1) else ""
        val type = if (scheme.startsWith("socks")) "socks5" else "http"
        val proxy = linkedMapOf<String, Any?>(
            "name" to name.ifEmpty { "$server:$port" },
            "type" to type,
            "server" to server,
            "port" to port,
        )
        insertString(proxy, "username", username)
        insertString(proxy, "password", password)
        if (tls) proxy["tls"] = true
        return proxy
    }

    // ------------------------------------------------------------------ utils

    private fun splitUri(raw: String, scheme: String): Triple<String, Map<String, String>, String>? {
        if (!raw.startsWith(scheme)) return null
        var body = raw.removePrefix(scheme)
        var name = ""
        body.split('#', limit = 2).let { parts ->
            if (parts.size == 2) {
                name = percentDecode(parts[1])
                body = parts[0]
            }
        }
        var query = emptyMap<String, String>()
        body.split('?', limit = 2).let { parts ->
            if (parts.size == 2) {
                query = parseQuery(parts[1])
                body = parts[0]
            }
        }
        return Triple(body, query, name)
    }

    private fun parseQuery(query: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        query.split('&').forEach { part ->
            val idx = part.indexOf('=')
            val key = percentDecode(if (idx < 0) part else part.substring(0, idx))
            if (key.isEmpty()) return@forEach
            map[key] = percentDecode(if (idx < 0) "" else part.substring(idx + 1))
        }
        return map
    }

    private fun splitHostPort(value: String): Triple<String, Int, String>? {
        val idx = value.lastIndexOf(':')
        if (idx <= 0) return null
        val host = value.substring(0, idx).trim().trimStart('[').trimEnd(']')
        // SIP002 links often look like userinfo@host:port/?plugin=...; trim the
        // path suffix so the port parses instead of failing on "8388/".
        val port = value.substring(idx + 1)
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()
            .toIntOrNull() ?: return null
        if (host.isEmpty()) return null
        return Triple(host, port, value)
    }

    private fun splitUserHostPort(value: String): Triple<String, String, Int>? {
        val idx = value.lastIndexOf('@')
        if (idx <= 0) return null
        val user = percentDecode(value.substring(0, idx))
        val hp = splitHostPort(value.substring(idx + 1)) ?: return null
        return Triple(user, hp.first, hp.second)
    }

    private fun decodeB64(value: String): String? {
        val compact = value.filterNot { it.isWhitespace() }
        if (compact.isEmpty()) return null
        var padded = compact.replace('-', '+').replace('_', '/')
        while (padded.length % 4 != 0) padded += "="
        return runCatching {
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun percentDecode(value: String): String {
        val out = StringBuilder(value.length)
        var index = 0
        while (index < value.length) {
            val ch = value[index]
            if (ch == '%' && index + 2 < value.length) {
                val hex = value.substring(index + 1, index + 3)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                    out.append(code.toChar())
                    index += 3
                    continue
                }
            }
            out.append(ch)
            index++
        }
        return out.toString()
    }

    private fun insertString(map: MutableMap<String, Any?>, key: String, value: String?) {
        if (value != null && value.trim().isNotEmpty()) map[key] = value
    }

    private fun insertBool(
        map: MutableMap<String, Any?>,
        key: String,
        query: Map<String, String>,
        queryKey: String,
    ) {
        val value = query[queryKey] ?: return
        map[key] = value.lowercase() in listOf("1", "true", "yes", "allow")
    }
}