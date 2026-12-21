@file:Suppress("UndocumentedPublicFunction")

package com.eignex.util.runtime.diagnostics

import java.lang.management.ManagementFactory
import java.util.concurrent.atomic.AtomicLong

private const val HEAP_SAMPLE_INTERVAL_MS = 10L

@Volatile
private var heapSampler: Thread? = null
private val heapPeak = AtomicLong(0)

@Synchronized
actual fun startHeapPeakSampler() {
    if (heapSampler?.isAlive == true) return
    val memory = ManagementFactory.getMemoryMXBean()
    heapSampler = Thread {
        try {
            while (true) {
                heapPeak.updateAndGet { maxOf(it, memory.heapMemoryUsage.used) }
                Thread.sleep(HEAP_SAMPLE_INTERVAL_MS)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }.apply {
        isDaemon = true
        name = "util-heap-peak"
        priority = Thread.MIN_PRIORITY
        start()
    }
}

@Suppress("ExplicitGarbageCollectionCall")
actual fun sampleHeap(): HeapSample? {
    // Include usage since the sampler's last poll before collecting.
    val sampling = heapSampler != null
    if (sampling) {
        heapPeak.updateAndGet { maxOf(it, ManagementFactory.getMemoryMXBean().heapMemoryUsage.used) }
    }
    System.gc()
    val runtime = Runtime.getRuntime()
    val retained = runtime.totalMemory() - runtime.freeMemory()
    // The pre-GC MXBean reading can lag the retained sample, even reporting zero at startup.
    val peak = if (sampling) heapPeak.updateAndGet { maxOf(it, retained) } else null
    return HeapSample(retained, runtime.totalMemory(), peak)
}

actual fun compilationTimeMillis(): Long? =
    ManagementFactory.getCompilationMXBean()?.takeIf { it.isCompilationTimeMonitoringSupported }?.totalCompilationTime
