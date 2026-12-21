package com.eignex.util.runtime.diagnostics

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RuntimeDiagnosticsTest {
    @Test
    fun `a heap sample reports live and committed bytes`() {
        val sample = assertNotNull(sampleHeap())

        assertTrue(sample.retainedBytes > 0L)
        assertTrue(sample.committedBytes >= sample.retainedBytes)
    }

    @Test
    fun `starting the sampler repeatedly retains a peak reading`() {
        startHeapPeakSampler()
        startHeapPeakSampler()

        val sample = assertNotNull(sampleHeap())

        assertTrue(assertNotNull(sample.peakBytes) >= sample.retainedBytes)
    }

    @Test
    fun `an interrupted sampler can restart without losing the recorded peak`() {
        fun sampler() = Thread.getAllStackTraces().keys.single { it.name == "util-heap-peak" }
        startHeapPeakSampler()
        val previous = assertNotNull(assertNotNull(sampleHeap()).peakBytes)
        val original = sampler()
        original.interrupt()
        original.join(5_000)
        assertFalse(original.isAlive)

        startHeapPeakSampler()
        startHeapPeakSampler()
        assertTrue(sampler().isAlive)
        val sample = assertNotNull(sampleHeap())
        assertTrue(assertNotNull(sample.peakBytes) >= maxOf(previous, sample.retainedBytes))
    }

    @Test
    fun `compilation counters are nonnegative when supported`() {
        compilationTimeMillis()?.let { assertTrue(it >= 0L) }
    }
}
