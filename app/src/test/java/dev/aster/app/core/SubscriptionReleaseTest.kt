package dev.aster.app.core

import dev.aster.app.data.AsterSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

class SubscriptionReleaseTest {
    private fun b64(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))

    @Test
    fun standardClashYamlIsPreserved() {
        val yaml = """
            port: 7890
            mode: rule
            proxies:
              - {name: demo, type: ss, server: 203.0.113.10, port: 8388, cipher: aes-256-gcm, password: pass}
            rules:
              - MATCH,DIRECT
        """.trimIndent()
        val out = SubscriptionContent.normalize(yaml)
        assertTrue(out.contains("proxies:"))
        assertTrue(out.contains("MATCH,DIRECT"))
    }

    @Test
    fun emptyContentIsRejected() {
        expectFail("") { SubscriptionContent.normalize(it) }
    }

    @Test
    fun htmlLandingPageIsRejected() {
        expectFail("<!doctype html><html><body>login</body></html>") {
            SubscriptionContent.normalize(it)
        }
    }

    @Test
    fun errorOnlyMappingIsRejected() {
        expectFail("""{"error":"expired","message":"token invalid"}""") {
            SubscriptionContent.normalize(it)
        }
    }

    @Test
    fun unknownTextIsRejectedInsteadOfSilentlyAccepted() {
        expectFail("hello world, this is not a subscription") {
            SubscriptionContent.normalize(it)
        }
    }

    @Test
    fun duplicateTopLevelKeysStillPassThroughAsClashConfig() {
        val yaml = "port: 7890\nport: 7891\nproxies: []\nrules:\n  - MATCH,DIRECT\n"
        val out = SubscriptionContent.normalize(yaml)
        assertTrue(out.contains("proxies: []"))
        assertTrue(out.contains("port: 7891"))
    }

    @Test
    fun largeClashConfigPassesThrough() {
        val yaml = buildString {
            append("port: 7890\nproxies: []\nrules:\n")
            repeat(20_000) { append("  - DOMAIN-SUFFIX,example$it.com,DIRECT\n") }
            append("  - MATCH,DIRECT\n")
        }
        val out = SubscriptionContent.normalize(yaml)
        assertTrue(out.endsWith("MATCH,DIRECT"))
    }

    @Test
    fun shadowrocketSurgeProxySectionIsConverted() {
        val conf = """
            [General]
            loglevel = notify
            [Proxy]
            Demo-SS = ss, 203.0.113.10, 8388, encrypt-method=aes-256-gcm, password=pass
            [Rule]
            FINAL,Proxy
        """.trimIndent()
        val out = SubscriptionContent.normalize(conf)
        assertTrue(out.contains("Demo-SS"))
        assertTrue(out.contains("type: ss"))
    }

    @Test
    fun base64SsNodeListIsConverted() {
        val link = "ss://YWVzLTI1Ni1nY206cGFzcw==@127.0.0.1:8388#SS-B64"
        val out = SubscriptionContent.normalize(b64(link))
        assertTrue(out.contains("SS-B64"))
        assertTrue(out.contains("type: ss"))
    }

    @Test
    fun anyTlsNodeLinkIsConverted() {
        val link = "anytls://pass@127.0.0.1:443?sni=example.com#AnyTLS-Demo"
        val out = SubscriptionContent.normalize(b64(link))
        assertTrue(out.contains("AnyTLS-Demo"))
        assertTrue(out.contains("type: anytls"))
    }

    @Test
    fun logLevelWarnIsNormalizedAndTunDisabled() {
        val source = """
            port: 7890
            mode: rule
            log-level: warn
            proxies: []
            rules:
              - MATCH,DIRECT
        """.trimIndent()
        val out = ConfigBuilder.patch(source, AsterSettings(logLevel = "warn"))
        assertTrue(out.contains("log-level: warning"))
        assertFalse(out.contains("log-level: warn\n"))
        assertTrue(out.contains("mixed-port: 7890"))
        assertTrue(out.contains("tun:\n  enable: false"))
    }

    private fun expectFail(input: String, block: (String) -> Unit) {
        try {
            block(input)
            fail("expected SubscriptionFetcher.FetchException")
        } catch (expected: SubscriptionFetcher.FetchException) {
            assertTrue(expected.message?.isNotBlank() == true)
        }
    }
}