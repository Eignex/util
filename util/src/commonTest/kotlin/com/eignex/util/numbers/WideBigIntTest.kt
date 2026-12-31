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

    @Test
    fun `wide multiplication handles max carries across Karatsuba and squaring thresholds`() {
        val widths = listOf(1, 2, 3, 16, 31, 32, 39, 40, 41, 63, 64, 65, 79, 80, 81, 128, 129, 257)
        for (words in widths) {
            val bits = words * 32
            val mask = (BIG_ONE shl bits) - BIG_ONE
            val expectedSquare = (BIG_ONE shl (bits * 2)) - (BIG_ONE shl (bits + 1)) + BIG_ONE
            assertEquals(expectedSquare, mask * mask, "same-ref square $words")
            assertEquals(-expectedSquare, mask * -mask, "negated-ref square $words")
            val copy = (BIG_ONE shl bits) - BIG_ONE
            assertEquals(expectedSquare, mask * copy, "equal-value square $words")
            assertEquals(expectedSquare, (mask + BIG_ONE) * (mask - BIG_ONE) + BIG_ONE, "diff-of-squares $words")
        }
        val pairs = listOf(
            39 to 40, 40 to 41, 40 to 79, 40 to 80, 40 to 81,
            45 to 150, 64 to 65, 64 to 195, 70 to 210, 129 to 260,
        )
        for ((aWords, bWords) in pairs) {
            val aBits = aWords * 32
            val bBits = bWords * 32
            val a = (BIG_ONE shl aBits) - BIG_ONE
            val b = (BIG_ONE shl bBits) - BIG_ONE
            val expected = (BIG_ONE shl (aBits + bBits)) - (BIG_ONE shl aBits) - (BIG_ONE shl bBits) + BIG_ONE
            assertEquals(expected, a * b, "$aWords x $bWords")
            assertEquals(expected, b * a, "$bWords x $aWords")
            assertEquals(-expected, (-a) * b, "-$aWords x $bWords")
        }
    }

    @Test
    fun `wide multiplication handles sparse zero runs and near-equal operands and small factors`() {
        val sparseA = (BIG_ONE shl (32 * 220)) + (BIG_ONE shl (32 * 95)) + BIG_ONE
        val sparseB = (BIG_ONE shl (32 * 140)) + (BIG_ONE shl (32 * 60)) + BIG_ONE
        val expectedSparse = (BIG_ONE shl (32 * 360)) + (BIG_ONE shl (32 * 280)) +
            (BIG_ONE shl (32 * 235)) + (BIG_ONE shl (32 * 220)) +
            (BIG_ONE shl (32 * 155)) + (BIG_ONE shl (32 * 140)) +
            (BIG_ONE shl (32 * 95)) + (BIG_ONE shl (32 * 60)) + BIG_ONE
        assertEquals(expectedSparse, sparseA * sparseB)
        assertEquals(expectedSparse, sparseB * sparseA)

        // All-zero low half and all-zero middle chunks exercise empty-slice paths.
        val zeroLow = (BIG_ONE shl (32 * 190)) + (BIG_ONE shl (32 * 100))
        val zeroLowExpected = (BIG_ONE shl (32 * 380)) + (BIG_ONE shl (32 * 290 + 1)) + (BIG_ONE shl (32 * 200))
        assertEquals(zeroLowExpected, zeroLow * zeroLow)
        assertEquals(zeroLowExpected, zeroLow * ((BIG_ONE shl (32 * 190)) + (BIG_ONE shl (32 * 100))))

        // Equal endpoints but distinct middle word must not take the squaring path.
        val base = (BIG_ONE shl (32 * 90)) + bigIntOf(0x1234_5678L)
        val shifted = base + (BIG_ONE shl (32 * 45))
        assertEquals(base * base + (base shl (32 * 45)), base * shifted)
        assertEquals(base * base + (base shl (32 * 45)), shifted * base)

        // Wide x small covers both single-word and two-word unsigned multipliers.
        val wide = (BIG_ONE shl (32 * 130)) - (BIG_ONE shl (32 * 65)) + bigIntOf(42)
        for (small in listOf(
            bigIntOf(0xffff_ffffuL),
            bigIntOf(1uL shl 32),
            bigIntOf(ULong.MAX_VALUE),
            -bigIntOf(ULong.MAX_VALUE),
        )) {
            assertEquals(wide * small, small * wide)
            assertEquals(wide, (wide * small) / small)
            assertEquals(BIG_ZERO, (wide * small).remainderOf(small))
        }
    }

    @Test
    fun `random wide products and squares satisfy distributivity and division identities`() {
        val random = Random(202683)
        fun randomWords(count: Int): BigInt {
            var value = bigIntOf((random.nextInt().toUInt() or 1u).toULong())
            repeat(count - 1) {
                value = (value shl 32) + bigIntOf(random.nextInt().toUInt().toULong())
            }
            return value
        }
        val widths = listOf(3, 39, 40, 41, 63, 64, 65, 95, 130, 210)
        for (i in 0 until 24) {
            val a = randomWords(widths[i % widths.size]).let { if (i % 3 == 0) -it else it }
            val b = randomWords(widths[(i * 3 + 1) % widths.size]).let { if (i % 2 == 0) -it else it }
            val c = randomWords(widths[(i * 5 + 2) % widths.size])

            val ab = a * b
            assertEquals(ab, b * a)
            assertEquals(a, ab / b)
            assertEquals(BIG_ZERO, ab.remainderOf(b))
            assertEquals((a + b) * c, a * c + b * c)

            val sq = a * a
            assertEquals(sq, (a + BIG_ONE) * (a - BIG_ONE) + BIG_ONE)
            assertEquals(sq, a * (a + BIG_ONE - BIG_ONE))
        }
    }

    @Test
    fun `very wide powers and squares match exact identities`() {
        val bits = 100_000
        val mask = (BIG_ONE shl bits) - BIG_ONE
        val expected = (BIG_ONE shl (bits * 2)) - (BIG_ONE shl (bits + 1)) + BIG_ONE
        assertEquals(expected, mask * mask)
        assertEquals(expected, (mask + BIG_ONE) * (mask - BIG_ONE) + BIG_ONE)
    }
}
