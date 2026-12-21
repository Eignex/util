@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction", "FunctionNaming")

package com.eignex.util.numbers

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WideBigIntTest {
    @Test
    fun `gcd restores common powers of two across word boundaries`() {
        for (shift in listOf(0, 1, 31, 32, 63, 64, 65, 95, 96, 123, 128, 192, 257)) {
            val factor = bigIntOf(3) shl shift
            val a = factor * bigIntOf(5)
            val b = factor * bigIntOf(8)
            assertEquals(factor, (-a).gcd(b))
            assertEquals(factor, (-b).gcd(-a))
            assertEquals(a, a.gcd(-a))
            assertEquals(b, BIG_ZERO.gcd(-b))
        }
    }

    @Test
    fun `gcd handles long borrows and unequal widths without changing the operands`() {
        for (width in listOf(65, 96, 127, 128, 129, 256, 511)) {
            val factor = (BIG_ONE shl (width - 1)) + BIG_ONE
            val product = factor * ((BIG_ONE shl 320) + bigIntOf(7))
            assertEquals(factor, product.gcd(-factor))
            assertEquals(factor, factor.gcd(product))
            assertEquals(BIG_ONE, factor.gcd(factor + BIG_TWO))
            assertEquals(factor, (factor * bigIntOf(5)).gcd(factor * bigIntOf(3)))
            assertEquals((BIG_ONE shl (width - 1)) + BIG_ONE, factor)
        }
    }

    @Test
    fun `division by two words corrects quotient digits at both normalization extremes`() {
        val quotient = (BIG_ONE shl 192) - BIG_ONE
        for (d in listOf(0x100000000uL, 0x100000001uL, 0x1ffffffffuL, 0x80000000ffffffffuL, ULong.MAX_VALUE)) {
            val divisor = bigIntOf(d)
            val remainder = divisor - BIG_ONE
            val dividend = quotient * divisor + remainder
            assertEquals(quotient, dividend / divisor)
            assertEquals(-remainder, (-dividend).remainderOf(divisor))
            assertEquals(-quotient - BIG_ONE, floorDiv(dividend, -divisor))
        }
    }

    @Test
    fun `unsigned products preserve the high half when both sign bits are set`() {
        val power = BIG_ONE shl 64
        val left = bigIntOf(ULong.MAX_VALUE)
        val right = bigIntOf((1uL shl 63) + 1uL)
        assertEquals((right shl 64) - right, left * right)
        assertEquals(-(power shl 64) + (power shl 1) - BIG_ONE, -left * left)
    }

    @Test
    fun `word boundaries promote and reduce without changing the value`() {
        for (width in listOf(31, 32, 63, 64, 65, 96, 128, 512)) {
            val power = BIG_ONE shl width
            val mask = power - BIG_ONE
            assertEquals(power, mask + BIG_ONE)
            assertEquals(-power, -mask - BIG_ONE)
            assertEquals((BIG_ONE shl (2 * width)) - (power shl 1) + BIG_ONE, mask * mask)
            assertEquals(mask, (mask shl width) shr width)
            assertEquals(-mask, (-(mask shl width) - BIG_ONE) shr width)
            assertEquals(bigIntOf(7), power - (power - bigIntOf(7)))
            assertEquals(bigIntOf(7).hashCode(), (power - (power - bigIntOf(7))).hashCode())
        }
    }

    @Test
    fun `division corrects an estimate that matches the top two words but exceeds the dividend`() {
        val base = BIG_ONE shl 32
        for (high in listOf(1uL, 0x80000000uL, 0xffffffffuL)) {
            val divisor = (bigIntOf(high) shl 64) + base + BIG_ONE
            // After consuming the high quotient word, the low partial dividend is divisor - 1.
            val dividend = divisor * (base + BIG_ONE) - BIG_ONE
            assertEquals(base, dividend / divisor)
            assertEquals(divisor - BIG_ONE, dividend.remainderOf(divisor))
            assertEquals(base - BIG_ONE, (base * divisor - BIG_ONE) / divisor)
        }
    }

    @Test
    fun `signed division reconstructs the dividend across mixed widths`() {
        val random = Random(19815)
        fun magnitude(words: Int): BigInt {
            var value = bigIntOf(random.nextLong().toULong() shr random.nextInt(64))
            repeat(words) { value = (value shl 64) + bigIntOf(random.nextLong().toULong()) }
            return value
        }
        repeat(400) {
            val dividend = magnitude(random.nextInt(1, 17))
            val divisor = magnitude(random.nextInt(9)) + BIG_ONE
            val a = if (random.nextBoolean()) dividend else -dividend
            val b = if (random.nextBoolean()) divisor else -divisor
            a.withQuotientAndRemainder(b) { q, r ->
                assertEquals(a, q * b + r)
                assertTrue(r.abs() < divisor)
                assertTrue(r.isZero() || r.signum() == a.signum())
                assertEquals(q, a / b)
                assertEquals(r, a.remainderOf(b))
            }
            assertEquals(a, parseBigInt(a.toString()))
            assertEquals(divisor, (divisor * (dividend + BIG_ONE)).gcd(divisor * dividend))
        }
    }

    @Test
    fun `decimal groups and the last finite floating point midpoint preserve exact rounding`() {
        for (digits in listOf("1000000000000000000000000001", "999999999".repeat(50), "1" + "0".repeat(900))) {
            assertEquals(digits, parseBigInt("+000$digits").toString())
            assertEquals("-$digits", parseBigInt("-$digits").toString())
        }
        val midpoint = (BIG_ONE shl 1024) - (BIG_ONE shl 970)
        assertEquals(Double.MAX_VALUE, (midpoint - BIG_ONE).toDouble())
        assertEquals(Double.POSITIVE_INFINITY, midpoint.toDouble())
        assertEquals(Double.NEGATIVE_INFINITY, (-midpoint).toDouble())
        assertEquals((BIG_ONE shl 1024) - (BIG_ONE shl 971), floorBigInt(Double.MAX_VALUE))
    }
}
