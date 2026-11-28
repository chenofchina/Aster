# Memory metrics

Aster displays process memory on the home screen and a detailed breakdown under **Settings → Resources & Status**.

## The number on the home screen

Complete chain:

1. `Home.kt` — `memoryMb = state.memoryBytes / (1024 * 1024)`
2. `AsterData.kt` — `memoryBytes = Core.queryMemory()`
3. `Core.kt` — `Libclash.queryMemory(): Long`
4. `libclash` Go wrapper — `QueryMemory() → tunnel.Memory()`
5. `tunnel.Memory()` — `statistic.DefaultManager.Memory()`
6. Mihomo `Manager.Memory()` — `updateMemory()` → `memory.GetMemoryInfo(pid)`
7. Linux — `/proc/<pid>/statm` field 2 (resident pages) × `os.Getpagesize()`

`pid` is `os.Getpid()`: **Mihomo and the Compose UI share one Linux process**. The displayed value is therefore whole-process **RSS**, not Go heap and not a separate “Mihomo process”. The old label “kernel memory” was misleading and has been renamed to “process memory / RSS including Aster UI”.

- Bytes → MiB: divided by `1024 * 1024`; the old “MB” label was wrong, now shown as MiB.
- No double counting: the value is a single RSS reading, not a sum of PSS/Java/native.
- No long-lived cache: Go refreshes statm on each call; Kotlin samples every 5 seconds. If `/proc` cannot be read, Go keeps the previous value.
- Default: 0 on exception; the UI shows `—`.

## Additional metrics (settings page)

| Metric | Source | Definition |
| --- | --- | --- |
| RSS | `Libclash.queryMemory()` / `/proc/self/statm` | resident set size of the whole app |
| VSS | `/proc/self/statm` field 1 | virtual address space |
| PSS | `Debug.MemoryInfo.totalPss` | proportional shared pages |
| Java Heap | `Runtime.totalMemory() - freeMemory()` | JVM heap |
| Native PSS | `Debug.MemoryInfo.nativePss` | Android native, includes Go but is not Go Heap |
| Go Heap Alloc/Inuse/Sys | not exposed by libclash | shown as “unavailable” |
| Go Runtime Sys | not exposed by libclash | shown as “unavailable” |
| GC count | not exposed by libclash | shown as “unavailable” |

The Android `libclash` API exposes only `queryMemory(): long`; it has no `runtime.MemStats` or `debug.ReadGCStats` bridge. Those five rows are deliberately marked unavailable rather than fabricated.

## Sampling (x86_64 emulator, 46-node config, TUN connected, no external traffic)

| Time | RSS | PSS | Java Heap | Native PSS |
| --- | --- | --- | --- | --- |
| 0 min | 197.3 MiB | 119.6 MiB | 5.8 MiB | 21.0 MiB |
| 1 min | 201.3 MiB | 123.8 MiB | 6.3 MiB | 20.9 MiB |
| 5 min | 204.1 MiB | 126.8 MiB | 8.1 MiB | 21.1 MiB |
| 10 min | 202.6 MiB | 125.1 MiB | 5.9 MiB | 21.1 MiB |
| 30 min | 206.3 MiB | 127.9 MiB | 7.9 MiB | 21.2 MiB |

Over 32 samples RSS stayed within 197.3–206.3 MiB and PSS within 119.6–127.9 MiB, with no monotonic growth. Switching between a default config and a 46-node config changed RSS by about 0.2 MB. A large VSS (~14.7 GiB) is normal Go address-space reservation and does not represent committed memory.

A 329 MiB home-screen reading on an arm64 device is the same RSS metric in a different process state/configuration; RSS counts shared pages in full, so it is expected to be noticeably higher than PSS.

## Recommendation

Use **PSS** as the primary user-facing “memory usage” number and show RSS as a secondary “RSS (includes UI)” number. A truly Mihomo-only figure would require running the core in a separate process or adding a MemStats bridge to libclash; neither is done here.