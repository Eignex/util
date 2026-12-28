@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction", "FunctionNaming")

package com.eignex.util.numbers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BigFractionTest {
    @Test
    fun `integer construction reuses zero and the two units`() {
        assertSame(BigFraction.ZERO, BigFraction.ofLong(0))
        assertSame(BigFraction.ONE, BigFraction.ofLong(1))
        assertSame(BigFraction.MINUS_ONE, BigFraction.ofLong(-1))
    }

    @Test
    fun `equal denominators reduce after addition and subtraction`() {
        val a = BigFraction.of(BIG_ONE, BIG_ONE shl 130)
        val b = BigFraction.of(bigIntOf(3), BIG_TWO shl 129)

        assertEquals(BigFraction.of(BIG_ONE, BIG_ONE shl 128), a + b)
        assertEquals(BigFraction.of(-BIG_ONE, BIG_ONE shl 129), a - b)
        assertEquals(BigFraction.ZERO, a + a.negated())
        assertEquals(BigFraction.ONE, q(5, 12) + q(7, 12))
    }

    @Test
    fun `fraction sums and differences should match the normalized cross product`() {
        for (a in fractionSamples) {
            for (b in fractionSamples) {
                assertEquals(BigFraction.of(a.num * b.den + b.num * a.den, a.den * b.den), a + b, "$a + $b")
                assertEquals(BigFraction.of(a.num * b.den - b.num * a.den, a.den * b.den), a - b, "$a - $b")
            }
        }
    }

    @Test
    fun `fraction equality and hashing should agree with normalized values`() {
        for (a in fractionSamples) {
            val copy = BigFraction.of(a.num * bigIntOf(7), a.den * bigIntOf(7))
            assertEquals(a, copy)
            assertEquals(a.hashCode(), copy.hashCode())
            for (b in fractionSamples) {
                val equal = (a.num * b.den).compareTo(b.num * a.den) == 0
                assertEquals(equal, a == b, "$a vs $b")
            }
        }
    }

    @Test
    fun `fraction construction should normalize signs and common factors`() {
        val samples = listOf(
            longArrayOf(0, -7, 0, 1),
            longArrayOf(17, 1, 17, 1),
            longArrayOf(17, -1, -17, 1),
            longArrayOf(1, 17, 1, 17),
            longArrayOf(-1, -17, 1, 17),
            longArrayOf(7, 11, 7, 11),
            longArrayOf(-7, 11, -7, 11),
            longArrayOf(21, -33, -7, 11),
            longArrayOf(Long.MIN_VALUE, 2, Long.MIN_VALUE / 2, 1),
        )
        for (sample in samples) {
            val value = BigFraction.of(bigIntOf(sample[0]), bigIntOf(sample[1]))

            assertEquals(bigIntOf(sample[2]), value.num)
            assertEquals(bigIntOf(sample[3]), value.den)
        }
    }

    @Test
    fun `IEEE conversion should give canonical fractions across exponent boundaries`() {
        val samples = listOf(
            Triple(0.0, bigIntOf(0), BIG_ONE),
            Triple(-0.0, bigIntOf(0), BIG_ONE),
            Triple(0.5, BIG_ONE, bigIntOf(2)),
            Triple(-1.0, -BIG_ONE, BIG_ONE),
            Triple(0.1, bigIntOf(3602879701896397L), BIG_ONE shl 55),
            Triple(1.0 / (1L shl 62), BIG_ONE, BIG_ONE shl 62),
            Triple(0.5 / (1L shl 62), BIG_ONE, BIG_ONE shl 63),
            Triple(Long.MIN_VALUE.toDouble(), bigIntOf(Long.MIN_VALUE), BIG_ONE),
            Triple(-Long.MIN_VALUE.toDouble(), BIG_ONE shl 63, BIG_ONE),
            Triple(3.0 * (1L shl 62), bigIntOf(3) shl 62, BIG_ONE),
            Triple(4.0 * (1L shl 62), BIG_ONE shl 64, BIG_ONE),
            Triple(Double.MIN_VALUE, BIG_ONE, BIG_ONE shl 1074),
            Triple(-Double.MIN_VALUE, -BIG_ONE, BIG_ONE shl 1074),
            Triple(Double.fromBits(2L), BIG_ONE, BIG_ONE shl 1073),
            Triple(Double.fromBits(3L), bigIntOf(3), BIG_ONE shl 1074),
            Triple(Double.fromBits(0x0010000000000000L), BIG_ONE, BIG_ONE shl 1022),
            Triple(Double.fromBits(0x000fffffffffffffL), bigIntOf(0x000fffffffffffffL), BIG_ONE shl 1074),
            Triple(Double.MAX_VALUE, bigIntOf(0x001fffffffffffffL) shl 971, BIG_ONE),
            Triple(-Double.MAX_VALUE, -(bigIntOf(0x001fffffffffffffL) shl 971), BIG_ONE),
        )
        for ((input, numerator, denominator) in samples) {
            val value = assertNotNull(BigFraction.ofDouble(input))

            assertEquals(numerator, value.num, "$input numerator")
            assertEquals(denominator, value.den, "$input denominator")
        }
    }

    @Test
    fun `IEEE conversion should decline every nonfinite input`() {
        for (input in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertNull(BigFraction.ofDouble(input))
        }
    }

    @Test
    fun `double conversion should preserve finite IEEE values across exponent boundaries`() {
        for (input in listOf(
            Double.MIN_VALUE, -Double.MIN_VALUE, Double.fromBits(3L),
            Double.fromBits(0x000fffffffffffffL), Double.fromBits(0x0010000000000000L),
            0.1, -0.1, Double.MAX_VALUE, -Double.MAX_VALUE,
        )) {
            assertEquals(input.toBits(), assertNotNull(BigFraction.ofDouble(input)).toDouble().toBits(), "$input")
        }
    }

    @Test
    fun `double conversion should divide fractions whose components exceed the IEEE range`() {
        val scale = BIG_ONE shl 4096
        val fraction = BigFraction.of(scale + BIG_ONE, scale * bigIntOf(2) + BIG_ONE)

        assertEquals(0.5, fraction.toDouble())
        assertEquals(-0.5, fraction.negated().toDouble())
    }

    @Test
    fun `double conversion should round halfway fractions to even`() {
        val denominator = BIG_ONE shl 53
        for ((offset, expected) in listOf(1 to 1.0, 3 to Double.fromBits(1.0.toBits() + 2))) {
            val fraction = BigFraction.of(denominator + bigIntOf(offset), denominator)

            assertEquals(expected, fraction.toDouble())
            assertEquals(-expected, fraction.negated().toDouble())
        }
    }

    @Test
    fun `double conversion should round underflow and overflow at their IEEE boundaries`() {
        val halfMinimum = BigFraction.of(BIG_ONE, BIG_ONE shl 1075)
        val aboveHalfMinimum = BigFraction.of(bigIntOf(3), BIG_ONE shl 1076)
        val overflow = BigFraction.of((BIG_ONE shl 1025) - (BIG_ONE shl 971), bigIntOf(2))

        assertEquals(0L, halfMinimum.toDouble().toBits())
        assertEquals(Long.MIN_VALUE, halfMinimum.negated().toDouble().toBits())
        assertEquals(Double.MIN_VALUE, aboveHalfMinimum.toDouble())
        assertEquals(Double.POSITIVE_INFINITY, overflow.toDouble())
        assertEquals(Double.NEGATIVE_INFINITY, overflow.negated().toDouble())
    }

    @Test
    fun `integer ceiling should round positive and negative fractions upward`() {
        for ((numerator, denominator, expected) in listOf(
            Triple(0L, 3L, 0L),
            Triple(4L, 2L, 2L),
            Triple(3L, 2L, 2L),
            Triple(-3L, 2L, -1L),
            Triple(-4L, 2L, -2L),
        )) {
            val fraction = BigFraction.of(bigIntOf(numerator), bigIntOf(denominator))

            assertEquals(bigIntOf(expected), fraction.ceilInteger())
        }
    }

    @Test
    fun `integer ceiling distinguishes a tiny remainder on either side of a large integer`() {
        val whole = BIG_ONE shl 100
        val den = BIG_ONE shl 160
        val above = BigFraction.of(whole * den + BIG_ONE, den)
        val below = BigFraction.of(whole * den - BIG_ONE, den)

        assertEquals(whole + BIG_ONE, above.ceilInteger())
        assertEquals(whole, below.ceilInteger())
        assertEquals(-whole, above.negated().ceilInteger())
        assertEquals(-whole + BIG_ONE, below.negated().ceilInteger())
    }

    @Test
    fun `compact bit lengths and integer predicates should match big components across boundaries`() {
        val cases = listOf(
            BigFraction.ZERO,
            BigFraction.ONE,
            BigFraction.MINUS_ONE,
            BigFraction.of(3L, 4L),
            BigFraction.of(-4L, 5L),
            BigFraction.of(Long.MAX_VALUE, 1L),
            BigFraction.of(Long.MIN_VALUE, 1L),
            BigFraction.of(Long.MIN_VALUE, 3L),
            BigFraction.of(1L, Long.MAX_VALUE),
            BigFraction.of(BIG_ONE shl 70, BIG_ONE),
            BigFraction.of(-(BIG_ONE shl 70), bigIntOf(3)),
            BigFraction.of(bigIntOf(3), BIG_ONE shl 70),
            BigFraction.of(BIG_ONE shl 90, (BIG_ONE shl 70) + BIG_ONE),
        )
        for (value in cases) {
            val expectedNumBits = value.num.magnitudeBitLength()
            val expectedDenBits = value.den.magnitudeBitLength()

            assertEquals(expectedNumBits, value.numeratorBitLength(), "$value num bits")
            assertEquals(expectedDenBits, value.denominatorBitLength(), "$value den bits")
            assertEquals(maxOf(expectedNumBits, expectedDenBits), value.maxBitLength(), "$value max bits")
            assertEquals(value.den == BIG_ONE, value.isInteger, "$value isInteger")
            val expectedNumLong = if (value.num.fitsLong()) value.num.toLong() else null
            val expectedDenLong = if (value.den.fitsLong()) value.den.toLong() else null
            assertEquals(expectedNumLong, value.numeratorLongOrNull(), "$value num long")
            assertEquals(expectedDenLong, value.denominatorLongOrNull(), "$value den long")
        }
        assertTrue(BigFraction.of(BIG_ONE shl 70, BIG_ONE).isInteger)
        assertFalse(BigFraction.of(BIG_ONE shl 70, bigIntOf(3)).isInteger)
    }

    @Test
    fun `long pair factory should normalize signs common factors and Long min boundaries`() {
        val pairs = listOf(
            0L to 5L,
            0L to Long.MIN_VALUE,
            3L to 3L,
            -3L to 3L,
            21L to -33L,
            -21L to -33L,
            Long.MIN_VALUE to 1L,
            Long.MIN_VALUE to 2L,
            Long.MIN_VALUE to 3L,
            Long.MIN_VALUE to -1L,
            Long.MIN_VALUE to -2L,
            Long.MIN_VALUE to -3L,
            Long.MIN_VALUE to Long.MIN_VALUE,
            Long.MIN_VALUE / 2L to Long.MIN_VALUE,
            1L to Long.MIN_VALUE,
            -1L to Long.MIN_VALUE,
            2L to Long.MIN_VALUE,
            -2L to Long.MIN_VALUE,
            Long.MAX_VALUE to Long.MIN_VALUE,
            -Long.MAX_VALUE to Long.MIN_VALUE,
        )
        for ((n, d) in pairs) {
            val actual = BigFraction.of(n, d)
            val expected = BigFraction.of(bigIntOf(n), bigIntOf(d))

            assertEquals(expected, actual, "$n/$d")
            assertEquals(expected.num, actual.num, "$n/$d num")
            assertEquals(expected.den, actual.den, "$n/$d den")
        }
        assertSame(BigFraction.ONE, BigFraction.of(3L, 3L))
        assertSame(BigFraction.MINUS_ONE, BigFraction.of(-3L, 3L))
        assertSame(BigFraction.ONE, BigFraction.of(Long.MIN_VALUE, Long.MIN_VALUE))
        assertFailsWith<IllegalArgumentException> { BigFraction.of(1L, 0L) }
    }

    @Test
    fun `floor and ceil integer long and fraction helpers agree across compact and wide boundaries`() {
        val cases = listOf(
            BigFraction.ZERO,
            BigFraction.ONE,
            BigFraction.MINUS_ONE,
            BigFraction.of(3L, 2L),
            BigFraction.of(-3L, 2L),
            BigFraction.of(4L, 2L),
            BigFraction.of(-4L, 2L),
            BigFraction.of(Long.MAX_VALUE, 1L),
            BigFraction.of(Long.MIN_VALUE, 1L),
            BigFraction.of(Long.MAX_VALUE, 2L),
            BigFraction.of(Long.MIN_VALUE, 3L),
            BigFraction.of(BIG_ONE, BIG_ONE shl 63),
            BigFraction.of(-BIG_ONE, BIG_ONE shl 63),
            BigFraction.of(BIG_ONE shl 63, bigIntOf(3)),
            BigFraction.of(-(BIG_ONE shl 63) - BIG_ONE, BIG_ONE shl 63),
            BigFraction.of((BIG_ONE shl 64) - BIG_ONE, BIG_TWO),
            BigFraction.of(-(BIG_ONE shl 64) - BIG_ONE, BIG_TWO),
            BigFraction.of((BIG_ONE shl 100) * (BIG_ONE shl 60) + BIG_ONE, BIG_ONE shl 60),
            BigFraction.of(-((BIG_ONE shl 100) * (BIG_ONE shl 60) + BIG_ONE), BIG_ONE shl 60),
        )
        for (value in cases) {
            val expectedFloor = floorDiv(value.num, value.den)
            val expectedCeil = ceilDiv(value.num, value.den)

            assertEquals(expectedFloor, value.floorInteger(), "$value floorInteger")
            assertEquals(expectedCeil, value.ceilInteger(), "$value ceilInteger")
            assertEquals(if (expectedFloor.fitsLong()) expectedFloor.toLong() else null, value.floorLongOrNull())
            assertEquals(if (expectedCeil.fitsLong()) expectedCeil.toLong() else null, value.ceilLongOrNull())
            assertEquals(BigFraction.of(expectedFloor, BIG_ONE), value.floor(), "$value floor")
            assertEquals(BigFraction.of(expectedCeil, BIG_ONE), value.ceil(), "$value ceil")
            assertEquals(value.floor().hashCode(), BigFraction.of(expectedFloor, BIG_ONE).hashCode())
            assertEquals(value.ceil().hashCode(), BigFraction.of(expectedCeil, BIG_ONE).hashCode())
        }
        assertSame(BigFraction.ZERO, BigFraction.of(1L, 2L).floor())
        assertSame(BigFraction.ONE, BigFraction.of(1L, 2L).ceil())
        assertSame(BigFraction.MINUS_ONE, BigFraction.of(-1L, 2L).floor())
        assertSame(BigFraction.ZERO, BigFraction.of(-1L, 2L).ceil())
        val exactWide = BigFraction.of(BIG_ONE shl 80, BIG_ONE)
        assertSame(exactWide, exactWide.floor())
        assertSame(exactWide, exactWide.ceil())
    }

    @Test
    fun `absolute value should drop the sign and keep a non-negative fraction`() {
        val wide = BigFraction.of(BIG_ONE shl 70, bigIntOf(3))
        val positive = q(3, 4)

        assertEquals(positive, q(-3, 4).abs())
        assertSame(positive, positive.abs())
        assertEquals(wide, wide.negated().abs())
        assertEquals(BigFraction.ofInteger(BIG_ONE shl 63), BigFraction.ofLong(Long.MIN_VALUE).abs())
    }

    @Test
    fun `integer fractions should equal the normalized fraction over one`() {
        for (value in listOf(BIG_ONE, bigIntOf(Long.MIN_VALUE), BIG_ONE shl 63, -(BIG_ONE shl 80))) {
            assertEquals(BigFraction.of(value, BIG_ONE), BigFraction.ofInteger(value))
        }
    }

    @Test
    fun `fractions should sort by numeric value`() {
        val wide = BigFraction.of(BIG_ONE shl 70, bigIntOf(3))

        assertEquals(
            listOf(wide.negated(), q(-1, 2), BigFraction.ZERO, q(1, 3), wide),
            listOf(q(1, 3), wide, BigFraction.ZERO, wide.negated(), q(-1, 2)).sorted(),
        )
    }

    private val fractionSamples = listOf(
        BigFraction.ZERO, BigFraction.ONE, BigFraction.MINUS_ONE, q(-6, 1), q(1, 2), q(-3, 4), q(5, 12),
        q(7, 18), q(6, 35), q(-10, 21), q(1, 1024), checkNotNull(BigFraction.ofDouble(0.1)),
        BigFraction.of(-(BIG_ONE shl 70), bigIntOf(3)),
    )

    private fun q(num: Long, den: Long) = BigFraction.of(bigIntOf(num), bigIntOf(den))
}
