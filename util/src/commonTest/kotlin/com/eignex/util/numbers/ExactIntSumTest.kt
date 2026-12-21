package com.eignex.util.numbers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExactIntSumTest {

    @Test
    fun `promotes through Long and Int128 to BigInt and demotes back cleanly`() {
        val sum = ExactIntSum()
        assertTrue(sum.isZero())
        assertTrue(sum.fitsLong())

        // Long -> Int128
        sum.add(Long.MAX_VALUE)
        sum.add(1L)
        assertFalse(sum.fitsLong())
        assertEquals(bigIntOf(Long.MAX_VALUE) + BIG_ONE, sum.toBigInt())
        assertEquals(1, sum.signum())
        assertEquals(Long.MAX_VALUE, sum.toLongSaturated())
        assertEquals(Long.MAX_VALUE, sum.saturatedAbsLong())

        // Int128 -> BigInt
        val far = 1L shl 62
        repeat(8) { sum.addProduct(Long.MAX_VALUE, far) }
        val expectedBig = bigIntOf(Long.MAX_VALUE) + BIG_ONE +
            bigIntOf(8) * bigIntOf(Long.MAX_VALUE) * bigIntOf(far)
        assertEquals(expectedBig, sum.toBigInt())
        assertEquals(expectedBig.toDouble().toRawBits(), sum.toDouble().toRawBits())

        // BigInt -> Int128 -> Long
        repeat(8) { sum.subtractProduct(Long.MAX_VALUE, far) }
        assertFalse(sum.fitsLong())
        assertEquals(bigIntOf(Long.MAX_VALUE) + BIG_ONE, sum.toBigInt())

        sum.subtract(1L)
        assertTrue(sum.fitsLong())
        assertEquals(Long.MAX_VALUE, sum.toLong())
        assertEquals(BigFraction.ofLong(Long.MAX_VALUE), sum.toFraction())
    }

    @Test
    fun `opposing deltas cancel exactly when the difference exceeds Long`() {
        val sum = ExactIntSum()
        sum.addDelta(Long.MAX_VALUE, Long.MIN_VALUE, Long.MAX_VALUE)
        assertFalse(sum.fitsLong())
        assertEquals(bigIntOf(Long.MAX_VALUE) * (bigIntOf(Long.MAX_VALUE) - bigIntOf(Long.MIN_VALUE)), sum.toBigInt())

        sum.addDelta(Long.MAX_VALUE, Long.MAX_VALUE, Long.MIN_VALUE)
        assertTrue(sum.isZero())
        assertTrue(sum.fitsLong())
        assertEquals(0.0, sum.toDouble())
    }

    @Test
    fun `subtracting below the signed minimum promotes and recovers exactly`() {
        val sum = ExactIntSum()
        val far = 1L shl 62
        // Reach -2^127 (exact signed 128-bit minimum).
        repeat(4) { sum.addProduct(Long.MIN_VALUE, far) }
        val min128 = bigIntOf(-4) * bigIntOf(Long.MIN_VALUE).abs() * bigIntOf(far)
        assertEquals(min128, sum.toBigInt())

        // Subtract 1 to escape 128 bits, then add back 2 to land inside 128 bits.
        sum.subtract(1L)
        assertEquals(min128 - BIG_ONE, sum.toBigInt())
        assertEquals(-1, sum.signum())
        assertEquals(Long.MIN_VALUE, sum.toLongSaturated())
        assertEquals(Long.MAX_VALUE, sum.saturatedAbsLong())

        sum.add(2L)
        assertEquals(min128 + BIG_ONE, sum.toBigInt())
        assertEquals((min128 + BIG_ONE).toDouble().toRawBits(), sum.toDouble().toRawBits())
    }

    @Test
    fun `signed 128 bit bounds include only the negative power of two`() {
        val limit = BIG_ONE shl 127
        assertFalse((-limit - BIG_ONE).fitsInt128())
        assertTrue((-limit).fitsInt128())
        assertTrue((limit - BIG_ONE).fitsInt128())
        assertFalse(limit.fitsInt128())

        val sum = ExactIntSum()
        sum.set(-limit)
        assertEquals(-limit, sum.toBigInt())
        sum.addDelta(1L, 1L, 0L)
        assertEquals(-limit - BIG_ONE, sum.toBigInt())
        sum.addDelta(1L, 0L, 1L)
        assertEquals(-limit, sum.toBigInt())
        sum.add(limit)
        assertTrue(sum.isZero())
    }

    @Test
    fun `delta with a wide difference retries overflowing products from the original sum`() {
        val initial = (BIG_ONE shl 127) - BIG_ONE
        val delta = bigIntOf(Long.MAX_VALUE) * (bigIntOf(Long.MAX_VALUE) - bigIntOf(Long.MIN_VALUE))
        val sum = ExactIntSum().apply { set(initial) }
        sum.addDelta(Long.MAX_VALUE, Long.MIN_VALUE, Long.MAX_VALUE)
        assertEquals(initial + delta, sum.toBigInt())
        sum.addDelta(Long.MAX_VALUE, Long.MAX_VALUE, Long.MIN_VALUE)
        assertEquals(initial, sum.toBigInt())
    }

    @Test
    fun `addition and subtraction match BigInt across widths and aliasing`() {
        val limit = BIG_ONE shl 127
        val values = listOf(-limit - BIG_ONE, -limit, bigIntOf(Long.MIN_VALUE), BIG_ONE, limit - BIG_ONE, limit)
        for (a in values) {
            val sum = ExactIntSum().apply { set(a) }
            sum.add(sum)
            assertEquals(a + a, sum.toBigInt())
            sum.subtract(sum)
            assertTrue(sum.isZero())
            for (b in values) {
                val other = ExactIntSum().apply { set(b) }
                sum.set(a)
                sum.add(other)
                assertEquals(a + b, sum.toBigInt())
                assertEquals((a + b).fitsLong(), sum.fitsLong())
                sum.set(a)
                sum.subtract(other)
                assertEquals(a - b, sum.toBigInt())
                assertEquals((a - b).fitsLong(), sum.fitsLong())
                assertEquals(b, other.toBigInt())
            }
        }
    }

    @Test
    fun `compareTo and copyFrom work across all tier combinations`() {
        val narrow = ExactIntSum().apply { set(-5L) }
        val mid = ExactIntSum().apply { addProduct(Long.MAX_VALUE, 4L) }
        val negMid = ExactIntSum().apply { subtractProduct(Long.MAX_VALUE, 4L) }
        val wide = ExactIntSum().apply { set(BIG_ONE shl 140) }
        val copy = ExactIntSum().apply { copyFrom(mid) }

        assertEquals(0, mid.compareTo(copy))
        assertTrue(negMid < narrow)
        assertTrue(narrow < mid)
        assertTrue(mid < wide)
        assertTrue(mid.compareTo(Long.MAX_VALUE) > 0)
        assertTrue(negMid.compareTo(Long.MIN_VALUE) < 0)
        assertTrue(wide.compareTo(BIG_ONE shl 139) > 0)

        // Aliasing add and subtract
        copy.add(copy)
        assertEquals(mid.toBigInt() * BIG_TWO, copy.toBigInt())
        copy.subtract(copy)
        assertTrue(copy.isZero())
    }

    @Test
    fun `toLong throws outside Long range and saturatedAbsLong handles Long MIN_VALUE`() {
        val minLong = ExactIntSum().apply { set(Long.MIN_VALUE) }
        assertTrue(minLong.fitsLong())
        assertEquals(Long.MIN_VALUE, minLong.toLong())
        assertEquals(Long.MAX_VALUE, minLong.saturatedAbsLong())

        minLong.subtract(1L)
        assertFalse(minLong.fitsLong())
        assertFailsWith<ArithmeticException> { minLong.toLong() }
    }

    @Test
    fun `BigInt operations handle wide coefficients and demote back to Long`() {
        val huge = BIG_ONE shl 100
        val sum = ExactIntSum()
        sum.addProduct(huge, 3L)
        sum.addDelta(huge, 3L, 1L)
        assertEquals(huge, sum.toBigInt())
        sum.subtract(huge)
        assertTrue(sum.isZero())
        assertTrue(sum.fitsLong())
    }
}
