# Changelog

## 1.0.8

- Sign release APKs with an offline project release key (keystore is not in the repository).
- Keep debug signing as the fallback for builds without `ASTER_KEYSTORE` environment variables.

## 1.0.7

- Expand the foreground status-bar notification with live download/upload speed, session traffic, active connections, process memory, current node and mode.
- Add notification actions: **Open** and **Disconnect**.
- Resolve nested proxy groups to the actual selected node for the notification title.
- Refresh the notification every 2 seconds while connected; skip updates when notifications are disabled.

## 1.0.6

- Add an in-app memory panel: process RSS, VSS, PSS, Java heap, native PSS, and explicit “unavailable” rows for Go Heap/GC (not exposed by libclash).
- Rename the home memory tile to “process memory / RSS including Aster UI” and show MiB instead of the misleading MB label.
- Fix profile switching: one tap switches directly, failures show the kernel error, and `busy` no longer gets stuck after a failed speed test.
- Add a proxies refresh button, refresh on page entry, and a reload action in the empty state.
- Normalize `log-level: warn` to `warning`; map unknown/trace values; migrate old preferences. Mihomo rejects `warn`, which previously prevented the core from loading.
- Improve subscription compatibility: HTTP/1.1-first retries for 421, gzip/deflate decoding, charset/UTF-8/GB18030 handling, raw URL preservation, Surge/Shadowrocket proxy sections, base64 SS lists, ANYTLS/SSR/Hysteria/socks/http links, and a text-level config patcher that avoids SnakeYAML failures on large configs.
- Add 11 subscription unit tests, README/CONTRIBUTING/SECURITY/docs, and sanitized demo screenshots.
- Remove unused `ACCESS_NETWORK_STATE` and `RECEIVE_BOOT_COMPLETED` permissions; document `QUERY_ALL_PACKAGES` and cleartext HTTP usage.

### Build artifacts

- `arm64-v8a` and `x86_64` release APKs (ABI split).
- These builds are signed with the Android debug keystore; replace the signing config before distributing as a production app.

## 1.0.5

- Fix `invalid log-level` caused by writing `warn` instead of `warning`.

## 1.0.4

- One-tap profile switching, proxy refresh button, switch error dialogs, and `busy` cleanup.

## 1.0.3

- Text-level config patching for large real-world YAML, UA fallback for 421/403, and charset-aware decoding.

## 1.0.0

- First end-to-end Android prototype with embedded Mihomo, VpnService TUN, Compose UI, subscriptions, proxies, connections and settings.