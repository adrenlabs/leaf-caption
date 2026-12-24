package com.renderleaf.leafcaption.transcription

import android.os.Debug
import java.io.File

/**
 * Reads OS-level process peak resident memory (VmHWM) from /proc/self/status so native
 * ONNX Runtime and mmap allocations are included. Falls back to Java + native heap if unavailable.
 */
object ProcessMemoryReader {
    private val vmHwmRegex = Regex("""^VmHWM:\s+(\d+)\s+kB$""", RegexOption.MULTILINE)
    private val vmRssRegex = Regex("""^VmRSS:\s+(\d+)\s+kB$""", RegexOption.MULTILINE)

    fun readPeakRssMb(procStatusFile: File = File("/proc/self/status")): Long {
        val parsed = runCatching {
            if (!procStatusFile.canRead()) return@runCatching null
            val content = procStatusFile.readText()
            parsePeakRssMb(content)
        }.getOrNull()

        if (parsed != null && parsed > 0L) return parsed

        val runtime = Runtime.getRuntime()
        val javaUsedBytes = runtime.totalMemory() - runtime.freeMemory()
        val nativeAllocatedBytes = runCatching { Debug.getNativeHeapAllocatedSize() }.getOrDefault(0L)
        return (javaUsedBytes + nativeAllocatedBytes) / (1024L * 1024L)
    }

    internal fun parsePeakRssMb(procStatusContent: String): Long? {
        val hwmKb = vmHwmRegex.find(procStatusContent)?.groupValues?.getOrNull(1)?.toLongOrNull()
        if (hwmKb != null && hwmKb > 0L) return hwmKb / 1024L
        val rssKb = vmRssRegex.find(procStatusContent)?.groupValues?.getOrNull(1)?.toLongOrNull()
        return rssKb?.takeIf { it > 0L }?.div(1024L)
    }
}
