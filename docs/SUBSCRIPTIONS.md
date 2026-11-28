# Subscription compatibility

Aster downloads subscriptions in the app process (the app is excluded from its own VPN), then hands the normalized content to the embedded Mihomo core for validation. This avoids the core's fake-IP DNS while the VPN is up.

## Download behavior

- URL forms: `http(s)://`, `clash://` / `clash-verge://` / `diodos://` with a `url=` parameter, bare host → `https://`.
- URL normalization keeps raw path/query encoding so tokens are not re-encoded.
- Timeouts: 8 s connect, 15 s per request, 45 s total; 10 redirects; 16 MiB body cap.
- Routes: direct first, then `127.0.0.1:7890` when the core is loaded. HTTP/1.1 is tried first, then the default protocol; 421 retries the same route with a fresh HTTP/1.1 connection.
- 5xx tries one alternate route; other 4xx do not retry.
- OkHttp transparently decompresses gzip; deflate has an explicit fallback. Text is decoded using the charset from `Content-Type`, then UTF-8, then GB18030, then lossy UTF-8.
- Basic auth in the URL is converted to an `Authorization: Basic` header and removed from the request URL.
- Subscription metadata: `subscription-userinfo` and `x-subscription-userinfo(-upload/-download/-total/-expire)`.

## Content normalization

- A mapping that looks like a Mihomo config is passed through verbatim and validated by the Go core. This includes rules-only, DNS-only and provider-only files, and large real-world YAML.
- Single-key `content`/`config`/`data` wrappers are unwrapped (up to 3 levels).
- HTML landing pages, error-only mappings, and sing-box `outbounds` without `proxies` are rejected with readable Chinese errors.
- Surge/Shadowrocket `[Proxy]` sections are converted.
- Base64 payloads (standard/URL-safe, padded or not) are decoded up to two levels.
- Share links supported: `ss`, `ssr`, `vmess`, `trojan`, `vless`, `hysteria`, `hysteria2`/`hy2`, `tuic`, `anytls`, `socks5`, `http(s)`.
- Unknown lines in a node list are skipped if at least one valid node remains; an all-unknown payload fails with the first line included in the error.
- Configuration overrides (`mixed-port`, `tun.enable=false`, `mode`, `log-level`, `profile`) are applied with a text-level patcher, so a SnakeYAML failure on a large valid config cannot destroy the original.

## Failure behavior

- Content is validated by `Libclash.fetchAndValid` before replacing the active profile.
- On validation failure the staging directory is deleted and the existing profile remains untouched.
- Import/update errors are surfaced in a dialog; the app does not pretend success.

## Automated tests

`app/src/test/java/dev/aster/app/core/SubscriptionReleaseTest.kt` covers:

- standard Clash YAML passthrough
- empty content rejection
- HTML rejection
- error-only JSON rejection
- unknown-text rejection
- duplicate top-level keys passthrough
- large Clash config passthrough
- Surge `[Proxy]` conversion
- base64 SS node list conversion
- ANYTLS link conversion
- `log-level: warn → warning` and `tun.enable=false` patching

Run with:

```bash
./gradlew :app:testReleaseUnitTest
```

## Not covered / known limits

- Malformed field types, null values, empty arrays, unexpected nesting and provider references to missing nodes are passed to the Go core; those cases are not all unit-tested here. The core’s validation error is shown to the user.
- XML/HTML wrappers are not specially unpacked; a webpage returns an error.
- AGE-encrypted subscriptions are not supported.
- Interrupted updates are protected by staging + validation, but no resume support exists.
- Real-device network behavior for every provider cannot be exhaustively verified.