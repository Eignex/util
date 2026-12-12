package com.eignex.util.numbers

import kotlin.test.Test
import kotlin.test.assertEquals

class GreatestCommonDivisorTest {
    @Test
    fun `gcd magnitude ignores the operand signs`() {
        assertEquals(6uL, gcdMagnitude(-18L, 24L))
    }

    @Test
    fun `gcd magnitude is zero for two zeros`() {
        assertEquals(0uL, gcdMagnitude(0L, 0L))
    }

    @Test
    fun `gcd magnitude represents the full magnitude of the minimum long`() {
        assertEquals(1uL shl 63, gcdMagnitude(0L, Long.MIN_VALUE))
    }

    @Test
    fun `gcd magnitude reduces the minimum long by a nonzero operand`() {
        assertEquals(4uL, gcdMagnitude(Long.MIN_VALUE, -12L))
    }

    @Test
    fun `gcd magnitude handles the minimum long and negative one`() {
        assertEquals(1uL, gcdMagnitude(Long.MIN_VALUE, -1L))
    }
}
