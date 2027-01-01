@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction", "FunctionNaming")

package com.eignex.util.numbers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BigIntTest {

    private val twoTo64 = BIG_ONE shl 64

    @Test
    fun `low bits match nonnegative residues across word boundaries`() {
        val high = BIG_ONE shl 193
        for (width in listOf(0, 1, 31, 32, 33, 63, 64, 65, 95, 96, 97, 128, 193, 257)) {
            val modulus = BIG_ONE shl width
            for (value in listOf(BIG_ZERO, BIG_ONE, modulus, modulus - BIG_ONE, modulus + BIG_ONE,
                twoTo64, high, high + twoTo64 + BIG_TEN)) {
                for (input in listOf(value, -value)) {
                    val remainder = input % modulus
                    val expected = if (remainder < BIG_ZERO) remainder + modulus else remainder
                    assertEquals(expected, input.lowBits(width), "input=$input width=$width")
                }
            }
        }
    }

    @Test
    fun `low bits reject negative widths and keep a fitting value at maximum width`() {
        assertFailsWith<IllegalArgumentException> { BIG_ZERO.lowBits(-1) }
        assertEquals(twoTo64, twoTo64.lowBits(Int.MAX_VALUE))
    }

    @Test
    fun `large integer rounding distinguishes the two sides of a halfway value`() {
        for (exponent in listOf(64, 100, 126, 256, 512, 1023)) {
            val power = BIG_ONE shl exponent
            val midpoint = power + (BIG_ONE shl (exponent - 53))
            val lower = Double.fromBits((exponent + 1023L) shl 52)
            val upper = Double.fromBits(lower.toBits() + 1)
            assertEquals(lower, (midpoint - BIG_ONE).toDouble(), "below, exponent $exponent")
            assertEquals(lower, midpoint.toDouble(), "tie, exponent $exponent")
            assertEquals(upper, (midpoint + BIG_ONE).toDouble(), "above, exponent $exponent")
            assertEquals(-upper, (-midpoint - BIG_ONE).toDouble(), "negative, exponent $exponent")
        }
    }

    @Test
    fun `low bits survive conversion of integers spanning many words`() {
        val high = BIG_ONE shl 512
        for (low in listOf(0L, 1L, -1L, Long.MIN_VALUE, Long.MAX_VALUE)) {
            assertEquals(low, (high + bigIntOf(low)).toLong())
            assertEquals(low, (bigIntOf(low) - high).toLong())
        }
    }

    @Test
    fun `division should truncate toward zero`() {
        assertEquals(bigIntOf(-3), bigIntOf(-7) / bigIntOf(2))
        assertEquals(bigIntOf(-3), bigIntOf(7) / bigIntOf(-2))
        assertEquals(bigIntOf(3), bigIntOf(-7) / bigIntOf(-2))
    }

    @Test
    fun `remainder should take the sign of the dividend`() {
        assertEquals(bigIntOf(-1), bigIntOf(-7).remainderOf(bigIntOf(2)))
        assertEquals(bigIntOf(1), bigIntOf(7).remainderOf(bigIntOf(-2)))
        assertEquals(bigIntOf(-1), bigIntOf(-7).remainderOf(bigIntOf(-2)))
        assertEquals(BIG_ZERO, bigIntOf(-6).remainderOf(bigIntOf(-2)))
    }

    @Test
    fun `combined division matches truncation and the dividend signed remainder`() {
        val divisor = (BIG_ONE shl 90) + BIG_ONE
        val multiple = divisor * (BIG_ONE shl 130)
        for (a in listOf(BIG_ZERO, BIG_ONE, -BIG_ONE, multiple, multiple + BIG_TWO, -multiple - BIG_TWO)) {
            for (b in listOf(divisor, -divisor)) {
                a.withQuotientAndRemainder(b) { quotient, remainder ->
                    assertEquals(a / b, quotient)
                    assertEquals(a.remainderOf(b), remainder)
                }
            }
        }
    }

    @Test
    fun `division and remainder by zero should throw`() {
        assertFailsWith<ArithmeticException> { BIG_ONE / BIG_ZERO }
        assertFailsWith<ArithmeticException> { BIG_ONE.remainderOf(BIG_ZERO) }
        assertFailsWith<ArithmeticException> { BIG_ONE.withQuotientAndRemainder(BIG_ZERO) { q, _ -> q } }
    }

    @Test
    fun `shr should shift the magnitude so a negative value rounds toward zero`() {
        assertEquals(bigIntOf(-2), bigIntOf(-5) shr 1)
        assertEquals(BIG_ZERO, bigIntOf(-1) shr 1)
        assertEquals(bigIntOf(-64), (-(BIG_ONE shl 70) - BIG_ONE) shr 64)
        assertEquals(bigIntOf(2), bigIntOf(5) shr 1)
    }

    @Test
    fun `shl should multiply by a power of two`() {
        assertEquals(-(twoTo64 + twoTo64 + twoTo64), bigIntOf(-3) shl 64)
    }

    @Test
    fun `negative shift distances are rejected on every platform`() {
        for (value in listOf(BIG_ZERO, BIG_ONE, -twoTo64)) {
            assertFailsWith<IllegalArgumentException> { value shl -1 }
            assertFailsWith<IllegalArgumentException> { value shr -1 }
        }
    }

    @Test
    fun `magnitudeBitLength should count the bits of the absolute value`() {
        assertEquals(0, BIG_ZERO.magnitudeBitLength())
        assertEquals(1, bigIntOf(-1).magnitudeBitLength())
        assertEquals(3, bigIntOf(-4).magnitudeBitLength())
        assertEquals(3, bigIntOf(-5).magnitudeBitLength())
        assertEquals(64, bigIntOf(Long.MIN_VALUE).magnitudeBitLength())
        assertEquals(65, twoTo64.magnitudeBitLength())
    }

    @Test
    fun `toLong should keep the low 64 bits of the two's complement`() {
        assertEquals(5L, (twoTo64 + bigIntOf(5)).toLong())
        assertEquals(-5L, (-twoTo64 - bigIntOf(5)).toLong())
        assertEquals(Long.MIN_VALUE, (BIG_ONE shl 63).toLong())
    }

    @Test
    fun `toLongExact should throw outside the Long range`() {
        assertEquals(Long.MIN_VALUE, bigIntOf(Long.MIN_VALUE).toLongExact())
        assertFailsWith<ArithmeticException> { (BIG_ONE shl 63).toLongExact() }
        assertFailsWith<ArithmeticException> { (bigIntOf(Long.MIN_VALUE) - BIG_ONE).toLongExact() }
    }

    @Test
    fun `toLongSaturated should clamp to the nearest Long`() {
        assertEquals(-7L, bigIntOf(-7).toLongSaturated())
        assertEquals(Long.MAX_VALUE, (BIG_ONE shl 63).toLongSaturated())
        assertEquals(Long.MIN_VALUE, (bigIntOf(Long.MIN_VALUE) - BIG_ONE).toLongSaturated())
    }

    @Test
    fun `fitsLong should accept exactly the Long range`() {
        assertTrue(bigIntOf(Long.MIN_VALUE).fitsLong())
        assertTrue(bigIntOf(Long.MAX_VALUE).fitsLong())
        assertFalse((bigIntOf(Long.MIN_VALUE) - BIG_ONE).fitsLong())
        assertFalse((bigIntOf(Long.MAX_VALUE) + BIG_ONE).fitsLong())
    }

    @Test
    fun `toDouble should round half to even and overflow to infinity`() {
        val twoTo53 = BIG_ONE shl 53
        assertEquals(9007199254740992.0, (twoTo53 + BIG_ONE).toDouble())
        assertEquals(9007199254740996.0, (twoTo53 + bigIntOf(3)).toDouble())
        val tenTo400 = parseBigInt("1" + "0".repeat(400))
        assertEquals(Double.POSITIVE_INFINITY, tenTo400.toDouble())
        assertEquals(Double.NEGATIVE_INFINITY, (-tenTo400).toDouble())
    }

    @Test
    fun `toString should render plain decimal`() {
        assertEquals("0", BIG_ZERO.toString())
        assertEquals("-123", bigIntOf(-123).toString())
        assertEquals("18446744073709551616", twoTo64.toString())
    }

    @Test
    fun `parseBigInt should read an optional sign and ASCII digits`() {
        assertEquals(bigIntOf(5), parseBigInt("+5"))
        assertEquals(BIG_ZERO, parseBigInt("-0"))
        assertEquals(bigIntOf(7), parseBigInt("007"))
        assertEquals(-twoTo64, parseBigInt("-18446744073709551616"))
    }

    @Test
    fun `parseBigInt should reject every other form`() {
        for (text in listOf("", "-", "1.0", "1e3", " 1", "0x10", "\u0661")) {
            assertFailsWith<NumberFormatException>(text) { parseBigInt(text) }
        }
    }

    @Test
    fun `bigIntOf should read an unsigned value past the Long range`() {
        assertEquals(twoTo64 - BIG_ONE, bigIntOf(ULong.MAX_VALUE))
    }

    @Test
    fun `floorBigInt should round toward negative infinity`() {
        assertEquals(bigIntOf(-3), floorBigInt(-2.5))
        assertEquals(BIG_TWO, floorBigInt(2.5))
        assertEquals(BIG_ZERO, floorBigInt(-0.0))
    }

    @Test
    fun `floorBigInt should be exact past the Long range`() {
        val value = (BIG_ONE shl 70) + (BIG_ONE shl 18)
        assertEquals(value, floorBigInt(1180591620717411565568.0))
        assertEquals(-value, floorBigInt(-1180591620717411565568.0))
    }

    @Test
    fun `floorBigInt should reject a non-finite value`() {
        assertFailsWith<IllegalArgumentException> { floorBigInt(Double.NaN) }
        assertFailsWith<IllegalArgumentException> { floorBigInt(Double.NEGATIVE_INFINITY) }
    }

    @Test
    fun `gcd should be non-negative and zero only for two zeros`() {
        assertEquals(bigIntOf(6), bigIntOf(-12).gcd(bigIntOf(18)))
        assertEquals(bigIntOf(5), BIG_ZERO.gcd(bigIntOf(-5)))
        assertEquals(BIG_ZERO, BIG_ZERO.gcd(BIG_ZERO))
    }

    @Test
    fun `lcm should be non-negative and zero when an operand is zero`() {
        assertEquals(bigIntOf(36), bigIntOf(-12).lcm(bigIntOf(18)))
        assertEquals(bigIntOf(5), BIG_ONE.lcm(bigIntOf(-5)))
        assertEquals(bigIntOf(5), bigIntOf(-5).lcm(BIG_ONE))
        assertEquals(BIG_ZERO, BIG_ZERO.lcm(bigIntOf(5)))
        assertEquals(BIG_ZERO, bigIntOf(5).lcm(BIG_ZERO))
    }

    @Test
    fun `equality and hashing should be by value`() {
        val built = twoTo64 * BIG_TEN
        val parsed = parseBigInt("184467440737095516160")
        assertEquals(built, parsed)
        assertEquals(built.hashCode(), parsed.hashCode())
    }

    @Test
    fun `compareTo should order by value across signs and widths`() {
        assertTrue(-twoTo64 < bigIntOf(-1))
        assertTrue(bigIntOf(-1) < BIG_ZERO)
        assertTrue(bigIntOf(Long.MAX_VALUE) < twoTo64)
        assertEquals(0, twoTo64.compareTo(parseBigInt("18446744073709551616")))
    }
}
