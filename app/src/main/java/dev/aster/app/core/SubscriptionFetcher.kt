package dev.aster.app.core

import android.content.Context
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * Port of FlyClash's `subscription_download.rs` (src-tauri), using OkHttp so the
 * transport behaves like FlyClash's reqwest: HTTP/2 first (SNI/Host handled by
 * the library), transparent gzip, then an HTTP/1.1 compatibility pass.
 *
 * FlyClash policy kept:
 * - URL normalization, quoted links, clash:// unwrapping, & in path, no fragment
 * - 8s connect / 15s request, 45s total, 10 redirects, 16 MiB cap, strict UTF-8
 * - routes: direct, then local core mixed port when running; 150ms between tries
 * - 5xx and 421 try an alternate route; other 4xx never retry
 * - subscription-userinfo and x-subscription-userinfo(-field)
 */
object SubscriptionFetcher {
    private const val TAG = "AsterSub"
    class FetchException(message: String) : Exception(message)

    private const val MAX_BODY = 16 * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 8_000L
    private const val CALL_TIMEOUT_MS = 15_000L
    private const val TOTAL_BUDGET_MS = 45_000L
    private const val MAX_REDIRECTS = 10
    private const val LOCAL_PROXY_PORT = 7890
    private const val ACCEPT = "*/*"

    private enum class Retry { None, Transport, ServerError }

    private class Failure(val detail: String, val retry: Retry) : Exception(detail)

    data class FetchedConfig(
        val content: String,
        val headers: Map<String, String>,
        val finalUrl: String,
    ) {
        val upload: Long get() = SubscriptionUserInfo.parse(headers).upload
        val download: Long get() = SubscriptionUserInfo.parse(headers).download
        val total: Long get() = SubscriptionUserInfo.parse(headers).total
        val expire: Long get() = SubscriptionUserInfo.parse(headers).expire
    }

    private data class UserInfo(val upload: Long, val download: Long, val total: Long, val expire: Long)

    private object SubscriptionUserInfo {
        fun parse(headers: Map<String, String>): UserInfo {
            val lower = headers.mapKeys { it.key.lowercase() }
            val main = lower.entries.firstOrNull {
                it.key.endsWith("subscription-userinfo") &&
                    !it.key.contains("-upload") && !it.key.contains("-download") &&
                    !it.key.contains("-total") && !it.key.contains("-expire")
            }?.value
            var upload = 0L
            var download = 0L
            var total = 0L
            var expire = 0L
            if (main != null) {
                main.split(';').forEach { part ->
                    val idx = part.indexOf('=')
                    if (idx < 0) return@forEach
                    val key = part.substring(0, idx).trim()
                    val value = part.substring(idx + 1).trim().toLongOrNull() ?: return@forEach
                    when (key) {
                        "upload" -> upload = value
                        "download" -> download = value
                        "total" -> total = value
                        "expire" -> expire = value
                    }
                }
            }
            fun field(suffix: String): Long? =
                lower.entries.firstOrNull { it.key.endsWith("subscription-userinfo-$suffix") }
                    ?.value?.trim()?.toLongOrNull()

            field("upload")?.let { upload = it }
            field("download")?.let { download = it }
            field("total")?.let { total = it }
            field("expire")?.let { expire = it }
            return UserInfo(upload, download, total, expire)
        }
    }

    fun normalizeUrl(rawInput: String): String {
        var input = rawInput.trim().trimStart('\uFEFF').trim()
        if (input.isEmpty()) throw FetchException("请输入订阅链接")
        if (input.length >= 2 &&
            ((input.startsWith("\"") && input.endsWith("\"")) ||
                (input.startsWith("'") && input.endsWith("'")))
        ) {
            input = input.substring(1, input.length - 1)
        }
        val normalized = if (input.contains("://")) input else "https://$input"
        var uri = try {
            URI(normalized)
        } catch (t: Throwable) {
            throw FetchException("订阅链接格式无效")
        }
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme in listOf("clash", "clash-verge", "diodos")) {
            val nested = parseQuery(uri.rawQuery.orEmpty())["url"]
                ?: throw FetchException("导入链接缺少 url 参数")
            uri = try {
                URI(nested)
            } catch (t: Throwable) {
                throw FetchException("导入链接中的订阅地址无效")
            }
        }
        val finalScheme = uri.scheme?.lowercase().orEmpty()
        if (finalScheme !in listOf("http", "https") || uri.host.isNullOrBlank()) {
            throw FetchException("订阅地址需使用 HTTP 或 HTTPS")
        }
        // Build from raw components: the java.net.URI multi-arg constructor would
        // re-encode an already percent-encoded path/query and corrupt tokens.
        var path = uri.rawPath.orEmpty().ifEmpty { "/" }
        var query = uri.rawQuery
        if (query == null && path.contains('&')) {
            val idx = path.indexOf('&')
            if (idx > 0) {
                query = path.substring(idx + 1)
                path = path.substring(0, idx)
            }
        }
        return buildString {
            append(uri.scheme).append("://").append(uri.rawAuthority).append(path)
            if (!query.isNullOrEmpty()) append('?').append(query)
        }
    }

    fun fetchConfig(
        context: Context,
        url: String,
        userAgent: String = "clash.meta",
    ): FetchedConfig {
        val normalized = normalizeUrl(url)
        val routes = mutableListOf<Proxy?>()
        routes.add(null)
        if (Core.isLoaded()) {
            routes.add(Proxy(Proxy.Type.HTTP, java.net.InetSocketAddress("127.0.0.1", LOCAL_PROXY_PORT)))
        }
        return download(normalized, userAgent.ifBlank { "clash.meta" }, routes)
    }

    fun normalizeLocalContent(content: String): String = SubscriptionContent.normalize(content)

    private fun download(url: String, ua: String, routes: List<Proxy?>): FetchedConfig {
        var last: FetchException? = null
        try {
            return downloadOnce(url, ua, routes)
        } catch (e: FetchException) {
            last = e
        }
        // 421 is often a CDN/SNI/Host mismatch. Try the HTTPS variant and the
        // Clash Verge UA once before giving up.
        if (last?.message?.let { it.contains("421") || it.contains("403") } == true) {
            if (url.startsWith("http://")) {
                val httpsUrl = "https://" + url.removePrefix("http://")
                    .replaceFirst(Regex("^([^/]+):80(?=/|$)"), "$1")
                try {
                    return downloadOnce(httpsUrl, ua, routes)
                } catch (e: FetchException) {
                    last = e
                }
            }
            val browserUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            // Airports often whitelist a single UA. clash.meta and
            // ClashMetaForAndroid are the two broadly accepted ones.
            val fallbackUas = listOf(
                "clash.meta",
                "ClashMetaForAndroid/2.11.36",
                "clash-verge/v2.3.2",
                browserUa,
            ).filter { it != ua }
            for (candidate in fallbackUas) {
                try {
                    return downloadOnce(url, candidate, routes)
                } catch (e: FetchException) {
                    last = e
                }
            }
        }
        throw last ?: FetchException("订阅下载失败")
    }

    private fun downloadOnce(url: String, ua: String, routes: List<Proxy?>): FetchedConfig {
        val deadline = System.currentTimeMillis() + TOTAL_BUDGET_MS
        var lastMessage = "订阅下载失败"
        for (compat in listOf(true, false)) {
            var index = 0
            while (index < routes.size) {
                if (System.currentTimeMillis() > deadline) {
                    throw FetchException("订阅下载及线路重试已超时，请检查订阅地址或网络后重试")
                }
                val route = routes[index]
                try {
                    return attempt(url, ua, route, compat)
                } catch (failure: Failure) {
                    when (failure.retry) {
                        Retry.None -> throw FetchException(failure.detail)
                        Retry.ServerError -> {
                            val alternate = routes.filterIndexed { i, _ -> i != index }
                                .firstOrNull { it != route }
                                ?: throw FetchException(failure.detail)
                            Thread.sleep(150)
                            try {
                                return attempt(url, ua, alternate, compat)
                            } catch (retryFailure: Failure) {
                                if (retryFailure.retry == Retry.Transport) {
                                    lastMessage = retryFailure.detail
                                } else {
                                    throw FetchException(retryFailure.detail)
                                }
                            }
                        }
                        Retry.Transport -> lastMessage = failure.detail
                    }
                }
                index++
                Thread.sleep(150)
            }
        }
        throw FetchException(
            if (System.currentTimeMillis() > deadline) {
                "订阅下载及线路重试已超时，请检查订阅地址或网络后重试"
            } else {
                lastMessage
            },
        )
    }

    private fun attempt(url: String, ua: String, proxy: Proxy?, compat: Boolean): FetchedConfig {
        var current = url
        var authorization: String? = null
        var authorizationHost: String? = null
        var redirects = 0
        var forceHttp1 = compat
        var misdirectedRetries = 0
        while (true) {
            val credentials = splitCredentials(current)
            val requestUrl = credentials.first
            credentials.second?.let { raw ->
                authorization = "Basic " + java.util.Base64.getEncoder()
                    .encodeToString(raw.toByteArray(Charsets.UTF_8))
                authorizationHost = runCatching { URI(requestUrl).host }.getOrNull()
            }

            val clientBuilder = OkHttpClient.Builder()
                .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .writeTimeout(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
            if (proxy != null) clientBuilder.proxy(proxy) else clientBuilder.proxy(Proxy.NO_PROXY)
            if (forceHttp1) clientBuilder.protocols(listOf(Protocol.HTTP_1_1))
            val client = clientBuilder.build()
            Log.d(TAG, "GET $requestUrl proxy=$proxy compat=$compat")

            val builder = Request.Builder()
                .url(requestUrl)
                .header("User-Agent", ua)
                .header("Accept", ACCEPT)
            if (forceHttp1) builder.header("Connection", "close")
            authorization?.let { builder.header("Authorization", it) }

            val response = try {
                client.newCall(builder.build()).execute()
            } catch (tls: SSLHandshakeException) {
                throw Failure("订阅服务器 TLS 协议或证书校验失败，请检查服务器证书和本机时间", Retry.Transport)
            } catch (tls: SSLPeerUnverifiedException) {
                throw Failure("订阅服务器 TLS 协议或证书校验失败，请检查服务器证书和本机时间", Retry.Transport)
            } catch (tls: SSLException) {
                throw Failure("订阅服务器 TLS 协议或证书校验失败，请检查服务器证书和本机时间", Retry.Transport)
            } catch (timeout: SocketTimeoutException) {
                throw Failure("订阅下载超时，请检查网络或代理节点后重试", Retry.Transport)
            } catch (timeout: java.io.InterruptedIOException) {
                throw Failure("订阅下载超时，请检查网络或代理节点后重试", Retry.Transport)
            } catch (dns: UnknownHostException) {
                throw Failure("连接订阅服务器失败，请检查网络、DNS 或代理设置", Retry.Transport)
            } catch (connect: ConnectException) {
                throw Failure("连接订阅服务器失败，请检查网络、DNS 或代理设置", Retry.Transport)
            } catch (bad: IllegalArgumentException) {
                throw Failure("订阅请求参数无效，请检查链接与 User-Agent", Retry.None)
            } catch (other: java.io.IOException) {
                throw Failure("订阅连接被中断或重置（ECONNRESET），请检查线路或稍后重试", Retry.Transport)
            }

            response.use { resp ->
                if (resp.code in 300..399) {
                    val location = resp.header("Location")
                    if (location.isNullOrBlank() || ++redirects > MAX_REDIRECTS) {
                        throw Failure("订阅链接重定向次数过多", Retry.None)
                    }
                    val next = resp.request.url.resolve(location)?.toString()
                        ?: throw Failure("订阅链接重定向次数过多", Retry.None)
                    current = next
                    if (authorization != null) {
                        val nextHost = runCatching { URI(current).host }.getOrNull()
                        if (nextHost != authorizationHost) authorization = null
                    }
                    return@use
                }

                Log.d(TAG, "HTTP ${resp.code} len=${resp.body?.contentLength()}")
                if (!resp.isSuccessful) {
                    // 421 is commonly an HTTP/2 connection-coalescing rejection;
                    // retry once or twice over a fresh HTTP/1.1 connection.
                    if (resp.code == 421 && misdirectedRetries < 2) {
                        misdirectedRetries++
                        forceHttp1 = true
                        Thread.sleep(60)
                        return@use
                    }
                    val message = when (resp.code) {
                        401, 403 -> "订阅服务器拒绝访问（HTTP ${resp.code}），请检查订阅是否失效、请求头或服务器访问限制"
                        404, 410 -> "订阅链接不存在或已失效（HTTP ${resp.code}）"
                        429 -> "订阅服务器请求频率限制（HTTP 429），请稍后重试"
                        else -> "订阅服务器返回 HTTP ${resp.code}"
                    }
                    val retry = when {
                        resp.code == 421 -> Retry.Transport
                        resp.code in 500..599 -> Retry.ServerError
                        else -> Retry.None
                    }
                    throw Failure(message, retry)
                }

                val headers = resp.headers.toMultimap()
                    .mapKeys { it.key.lowercase() }
                    .mapValues { entry -> entry.value.firstOrNull().orEmpty() }
                val raw = try {
                    resp.body?.byteStream()?.use { readBody(it) } ?: ByteArray(0)
                } catch (t: Failure) {
                    throw t
                } catch (t: Exception) {
                    throw Failure("订阅连接被中断或重置（ECONNRESET），请检查线路或稍后重试", Retry.Transport)
                }
                if (raw.size > MAX_BODY) {
                    throw Failure("订阅文件超过 16 MiB，请检查下载地址", Retry.None)
                }
                Log.d(TAG, "raw=${raw.size} enc=${headers["content-encoding"]}")
                val body = decompressBody(raw, headers["content-encoding"].orEmpty())
                val text = decodeBody(body, headers["content-type"])
                val content = try {
                    SubscriptionContent.normalize(text)
                } catch (e: FetchException) {
                    throw Failure(e.message ?: "配置格式未识别", Retry.None)
                }
                return FetchedConfig(content, headers, current)
            }
        }
    }

    private fun decompressBody(raw: ByteArray, contentEncoding: String): ByteArray {
        val encoding = contentEncoding.lowercase()
        if (encoding.contains("gzip") || looksGzip(raw)) {
            runCatching { GZIPInputStream(raw.inputStream()).use { readBody(it) } }
                .getOrNull()?.let { return it }
        }
        if (encoding.contains("deflate")) {
            inflateDeflate(raw)?.let { return it }
        }
        return raw
    }

    private fun inflateDeflate(raw: ByteArray): ByteArray? {
        runCatching { InflaterInputStream(raw.inputStream()).use { readBody(it) } }
            .getOrNull()?.let { return it }
        return runCatching {
            InflaterInputStream(raw.inputStream(), java.util.zip.Inflater(true)).use { readBody(it) }
        }.getOrNull()
    }

    private fun looksGzip(raw: ByteArray): Boolean =
        raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()

    private fun readBody(input: java.io.InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > MAX_BODY) throw Failure("订阅文件超过 16 MiB，请检查下载地址", Retry.None)
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeBody(bytes: ByteArray, contentType: String?): String {
        val declared = Regex("charset\\s*=\\s*([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE)
            .find(contentType.orEmpty())
            ?.groupValues?.getOrNull(1)
            ?.let { runCatching { java.nio.charset.Charset.forName(it) }.getOrNull() }
        if (declared != null && declared != Charsets.UTF_8) {
            strictDecode(bytes, declared)?.let { return it }
        }
        strictDecode(bytes, Charsets.UTF_8)?.let { return it }
        // Clash Verge reads the body through reqwest's charset-aware text();
        // don't reject a whole subscription over a legacy encoding.
        strictDecode(
            bytes,
            runCatching { java.nio.charset.Charset.forName("GB18030") }.getOrNull(),
        )?.let { return it }
        return String(bytes, Charsets.UTF_8)
    }

    private fun strictDecode(bytes: ByteArray, charset: java.nio.charset.Charset?): String? {
        if (charset == null) return null
        return runCatching {
            charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        }.getOrNull()
    }

    private fun splitCredentials(url: String): Pair<String, String?> {
        return try {
            val uri = URI(url)
            val userInfo = uri.rawUserInfo ?: return url to null
            val decoded = decodePercent(userInfo)
            val clean = url.replaceFirst(
                Regex("^([a-zA-Z][a-zA-Z0-9+.\\-]*://)[^/@]+@"),
                "$1",
            )
            clean to decoded
        } catch (t: Throwable) {
            url to null
        }
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isEmpty()) return emptyMap()
        val map = linkedMapOf<String, String>()
        rawQuery.split('&').forEach { part ->
            val idx = part.indexOf('=')
            val key = decodePercent(if (idx < 0) part else part.substring(0, idx))
            if (key.isEmpty()) return@forEach
            map[key] = decodePercent(if (idx < 0) "" else part.substring(idx + 1))
        }
        return map
    }

    private fun decodePercent(value: String): String {
        return try {
            URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
        } catch (t: Throwable) {
            value
        }
    }
}