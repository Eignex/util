package com.eignex.util.time

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class EpochClockTest {
    @Test
    fun `epochNanos never decreases across successive calls`() {
        val samples = LongArray(1_000) { epochNanos() }
        for (i in 1 until samples.size) {
            assertTrue(samples[i] >= samples[i - 1], "sample[$i]=${samples[i]} < sample[${i - 1}]=${samples[i - 1]}")
        }
    }

    @Test
    fun `epochNanos counts nanoseconds since the Unix epoch`() {
        val before = Clock.System.now()
        val stamp = Instant.fromEpochSeconds(0L, epochNanos())
        val after = Clock.System.now()
        assertTrue(stamp in (before - 1.seconds)..(after + 1.seconds), "$stamp outside [$before, $after]")
    }
}
