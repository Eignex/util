@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction", "FunctionNaming")

package com.eignex.util.numbers

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CompactBigFractionTest {
    @Test
    fun `overflowing comparison preserves a one unit difference and signed limits`() {
        fun fraction(n: Long, d: Long) = BigFraction.of(bigIntOf(n), bigIntOf(d))
        fun assertLess(a: BigFraction, b: BigFraction) {
            assertEquals(-1, a.compareTo(b))
            assertEquals(1, b.compareTo(a))
        }

        // The two products differ by one even though both occupy 126 bits.
        val m = Long.MAX_VALUE
        val a = fraction(m - 2, m - 1)
        val b = fraction(m - 1, m)
        assertLess(a, b)
        assertLess(b.negated(), a.negated())
        assertLess(fraction(Long.MIN_VALUE, m), BigFraction.MINUS_ONE)
        assertLess(fraction(Long.MIN_VALUE, 3), fraction(-1, 2))
        assertLess(fraction(1, 2), fraction(m, 3))
    }

    @Test
    fun `exact Long projection accepts only normalized integers in range`() {
        for (n in listOf(Long.MIN_VALUE, -1L, 0L, 1L, Long.MAX_VALUE)) {
            assertEquals(n, BigFraction.ofLong(n).toLongExactOrNull())
            assertEquals(n, BigFraction.of(bigIntOf(n) shl 80, BIG_ONE shl 80).toLongExactOrNull())
        }
        val high = BigFraction.ofLong(Long.MAX_VALUE) + BigFraction.ONE
        assertNull(high.toLongExactOrNull())
        assertNull((high.negated() - BigFraction.ONE).toLongExactOrNull())
        assertNull(high.reciprocal().toLongExactOrNull())
        assertNull(BigFraction.of(-BIG_ONE, BIG_TWO).toLongExactOrNull())
        assertEquals(Long.MIN_VALUE, high.negated().toLongExactOrNull())
    }

    @Test
    fun `overflow and cancellation preserve canonical values across the Long boundary`() {
        val max = BigFraction.ofLong(Long.MAX_VALUE)
        val min = BigFraction.ofLong(Long.MIN_VALUE)
        val beyond = max + BigFraction.ONE
        assertEquals(BIG_ONE shl 63, beyond.num)
        assertEquals(min, beyond.negated())
        assertEquals(beyond, min.negated())
        assertEquals(beyond, min * BigFraction.MINUS_ONE)
        assertEquals(min, (min - BigFraction.ONE) + BigFraction.ONE)
        assertEquals(BigFraction.ZERO, beyond + min)
        assertEquals(BigFraction.ONE, beyond * beyond.reciprocal())
        assertEquals(min, min.reciprocal().reciprocal())
        assertEquals(BigFraction.of(-BIG_ONE, BIG_ONE shl 63), min.reciprocal())
        assertEquals(beyond, BigFraction.of(min.num, -BIG_ONE))

        // The unreduced sum overflows, but dividing out the common factor brings it back into range.
        val half = BigFraction.of(max.num, BIG_TWO)
        assertEquals(max, half + half)
        assertEquals(max.hashCode(), (half + half).hashCode())
        assertEquals(max, half - half.negated())
        val tiny = max.reciprocal()
        assertEquals(max.num * max.num, (tiny * tiny).den)
        assertEquals(BigFraction.ONE, tiny * max)
        assertEquals(BigFraction.ofLong(2), BigFraction.of(BIG_ONE shl 100, BIG_ONE shl 99))
    }

    @Test
    fun `arithmetic matches independently reduced BigInt cross products`() {
        val random = Random(53)
        fun component(bits: Int): BigInt = when (bits) {
            64 -> bigIntOf(random.nextLong())
            96 -> (bigIntOf(random.nextLong()) shl 32) + BIG_ONE
            else -> bigIntOf(random.nextLong() shr (64 - bits))
        }
        fun fraction(bits: Int): BigFraction {
            val n = component(bits)
            val d = component(bits)
            return BigFraction.of(n, if (d.isZero()) BIG_ONE else d)
        }
        val widths = listOf(12, 31, 32, 63, 64, 96)
        repeat(600) {
            val a = fraction(widths.random(random))
            val b = fraction(widths.random(random))
            val left = a.num * b.den
            val right = b.num * a.den
            val denominator = a.den * b.den
            assertReduced(left + right, denominator, a + b)
            assertReduced(left - right, denominator, a - b)
            assertReduced(a.num * b.num, denominator, a * b)
            assertEquals(left.compareTo(right).compareTo(0), a.compareTo(b).compareTo(0))
            assertEquals(floorDiv(a.num, a.den), a.floorInteger())
            assertEquals(ceilDiv(a.num, a.den), a.ceilInteger())
            assertEquals(BigFraction.of(floorDiv(a.num, a.den), BIG_ONE), a.floor())
            assertEquals(BigFraction.of(ceilDiv(a.num, a.den), BIG_ONE), a.ceil())
            if (!a.isZero) assertEquals(a, a.reciprocal().reciprocal())
        }
    }

    private fun assertReduced(n: BigInt, d: BigInt, actual: BigFraction) {
        val g = n.gcd(d)
        assertEquals(n / g, actual.num)
        assertEquals(d / g, actual.den)
    }
}
