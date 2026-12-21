package com.eignex.util.numbers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class Int128Test {

    private fun product(a: Long, b: Long): Int128 = Int128().apply { addProduct(a, b) }

    @Test
    fun `divExactByLong should divide a 128-bit product exactly`() {
        assertEquals(1_000_000_000_000L, product(1_000_000_000L, 1_000_000_000L).divExactByLong(1_000_000L))
        assertEquals(7L, product(7L, 11L).divExactByLong(11L))
    }

    @Test
    fun `divExactByLong should return null on a nonzero remainder`() {
        assertNull(product(7L, 11L).divExactByLong(10L))
    }

    @Test
    fun `divExactByLong should return sign-correct quotients for negative operands`() {
        assertEquals(-6L, product(-6L, 5L).divExactByLong(5L))
        assertEquals(10L, product(-6L, 5L).divExactByLong(-3L))
        assertEquals(6L, product(-6L, -5L).divExactByLong(5L))
    }

    @Test
    fun `divExactByLong should return null when the quotient does not fit a Long`() {
        // 4·(2⁶³−1) is a 65-bit magnitude; dividing by 1 cannot land in a Long.
        assertNull(product(Long.MAX_VALUE, 4L).divExactByLong(1L))
    }

    @Test
    fun `divExactByLong should return null for a zero divisor`() {
        assertNull(product(3L, 5L).divExactByLong(0L))
    }

    @Test
    fun `subtractProduct and subtractLong should be exact at Long extremes`() {
        val acc = Int128()
        acc.setLong(Long.MIN_VALUE)
        acc.subtractLong(Long.MIN_VALUE)
        assertEquals(0, acc.signum())
        assertEquals(0L, acc.toLong())

        acc.addProduct(Long.MIN_VALUE, Long.MIN_VALUE)
        assertEquals(bigIntOf(Long.MIN_VALUE) * bigIntOf(Long.MIN_VALUE), acc.toBigInt())
        acc.subtractProduct(Long.MIN_VALUE, Long.MIN_VALUE)
        assertEquals(0, acc.signum())
    }

    @Test
    fun `copyFrom should replicate value and overflow latch`() {
        val src = Int128().apply {
            addProduct(Long.MAX_VALUE, Long.MAX_VALUE)
            addProduct(Long.MAX_VALUE, Long.MAX_VALUE)
        }
        val dst = Int128().apply { copyFrom(src) }
        assertEquals(src.hi, dst.hi)
        assertEquals(src.lo, dst.lo)
        assertEquals(src.overflow, dst.overflow)
        assertEquals(src.toBigInt(), dst.toBigInt())
    }

    @Test
    fun `toDouble should match BigInt rounding to nearest even`() {
        val cases = listOf(
            Int128().apply { setLong(0L) },
            Int128().apply { setLong(Long.MIN_VALUE) },
            Int128().apply { addProduct(1L shl 62, 1L shl 62) },
            Int128().apply { subtractProduct(1L shl 62, 1L shl 62) },
            Int128().apply {
                // Exactly -2^127
                repeat(4) { addProduct(Long.MIN_VALUE, 1L shl 62) }
            },
            Int128().apply {
                // 2^127 - 1
                setRaw(Long.MAX_VALUE, -1L)
            },
            Int128().apply {
                // Exact tie to even at shift == 64 (even significand)
                setRaw(1L shl 52, Long.MIN_VALUE)
            },
            Int128().apply {
                // Exact tie to even at shift == 64 (odd significand rounds up)
                setRaw((1L shl 52) or 1L, Long.MIN_VALUE)
            },
            Int128().apply {
                // Just above tie at shift == 64 (sticky bit rounds up)
                setRaw(1L shl 52, Long.MIN_VALUE + 1L)
            },
            Int128().apply {
                // Negative near 2^64 (tests no catastrophic cancellation)
                setRaw(-2L, -5L)
            },
            Int128().apply {
                // shift == 65 (k == 1) boundary
                setRaw((1L shl 53) or 1L, 0L)
            },
        )
        for (value in cases) {
            assertEquals(value.toBigInt().toDouble().toRawBits(), value.toDouble().toRawBits())
        }
    }
}
