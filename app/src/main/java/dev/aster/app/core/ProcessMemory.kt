package dev.aster.app.core

import android.os.Debug
import android.system.Os
import android.system.OsConstants
import java.io.File

/**
 * Memory metrics for the process that hosts the embedded Mihomo core.
 *
 * Important: Libclash runs in the same Linux process as the Compose UI, so
 * /proc/self/statm RSS (what Libclash.queryMemory() returns) covers the whole
 * app, not a separate "Mihomo process".
 *
 * Go runtime metrics (HeapAlloc/HeapInuse/HeapSys/RuntimeSys/NumGC) are not
 * exposed by the libclash Java API, so they stay null and the UI shows
 * "不可用" instead of fabricating numbers.
 */
data class MemoryMetrics(
    val rssBytes: Long,
    val vssBytes: Long,
    val pssBytes: Long,
    val javaHeapBytes: Long,
    val nativePssBytes: Long,
    val codeBytes: Long,
    val graphicsBytes: Long,
    val goHeapAllocBytes: Long? = null,
    val goHeapInuseBytes: Long? = null,
    val goHeapSysBytes: Long? = null,
    val goRuntimeSysBytes: Long? = null,
    val gcCount: Long? = null,
    val sampledAt: Long = System.currentTimeMillis(),
)

object ProcessMemory {
    private val pageSize: Long = runCatching {
        Os.sysconf(OsConstants._SC_PAGESIZE)
    }.getOrDefault(4096L)

    fun sample(coreReportedRss: Long): MemoryMetrics {
        val statm = readStatm()
        val info = Debug.MemoryInfo()
        @Suppress("DEPRECATION")
        Debug.getMemoryInfo(info)
        val runtime = Runtime.getRuntime()
        return MemoryMetrics(
            rssBytes = if (coreReportedRss > 0) coreReportedRss else statm.second,
            vssBytes = statm.first,
            pssBytes = info.totalPss.toLong() * 1024L,
            javaHeapBytes = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L),
            nativePssBytes = info.nativePss.toLong() * 1024L,
            codeBytes = statBytes(info, "code"),
            graphicsBytes = statBytes(info, "graphics"),
        )
    }

    private fun statBytes(info: Debug.MemoryInfo, key: String): Long =
        runCatching { info.getMemoryStat(key)?.toLongOrNull()?.times(1024L) ?: 0L }
            .getOrDefault(0L)

    /** Returns (VSS bytes, RSS bytes) from /proc/self/statm. */
    private fun readStatm(): Pair<Long, Long> {
        return runCatching {
            val fields = File("/proc/self/statm").readText().trim().split(Regex("\\s+"))
            val vssPages = fields.getOrNull(0)?.toLongOrNull() ?: 0L
            val rssPages = fields.getOrNull(1)?.toLongOrNull() ?: 0L
            (vssPages * pageSize) to (rssPages * pageSize)
        }.getOrDefault(0L to 0L)
    }
}