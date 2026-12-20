package com.eignex.util.random

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DistributionsTest {
    @Test
    fun `nextBeta avoids overflow and cancellation for large shapes`() {
        val rng = Random(23)
        assertEquals(0.5, rng.nextBeta(Double.MAX_VALUE, Double.MAX_VALUE))
        val draw = rng.nextBeta(1.0, 1e30)
        assertTrue(draw > 0.0 && draw < 1e-27, "draw=$draw")
    }

    @Test
    fun `nextBeta with two fractional shapes matches the first two moments`() {
        val rng = Random(31)
        val draws = DoubleArray(20_000) { rng.nextBeta(0.25, 0.75) }
        assertEquals(0.25, draws.average(), 0.01)
        assertEquals(0.15625, draws.sumOf { it * it } / draws.size, 0.01)
    }

    @Test
    fun `nextBeta tiny shapes concentrate at the endpoints with the expected mean`() {
        val rng = Random(17)
        for (shape in listOf(1e-8, Double.MIN_VALUE)) {
            val draws = DoubleArray(2_000) { rng.nextBeta(shape, 3.0 * shape) }
            assertTrue(draws.all { it in 0.0..1.0 })
            assertTrue(draws.count { it in 0.01..0.99 } < 5)
            assertTrue(abs(draws.average() - 0.25) < 0.05)
        }
    }

    @Test
    fun `gamma and beta require finite shapes`() {
        val rng = Random(7)
        assertFailsWith<IllegalArgumentException> { rng.nextGamma(Double.POSITIVE_INFINITY) }
        assertFailsWith<IllegalArgumentException> { rng.nextBeta(Double.POSITIVE_INFINITY, 1.0) }
        assertFailsWith<IllegalArgumentException> { rng.nextBeta(1.0, Double.POSITIVE_INFINITY) }
    }

    @Test
    fun `nextPoissonOne has unit mean and variance`() {
        val random = Random(37)
        val count = 20_000
        var sum = 0.0
        var squaredSum = 0.0
        repeat(count) {
            val draw = random.nextPoissonOne()
            assertTrue(draw >= 0)
            sum += draw
            squaredSum += draw.toDouble() * draw
        }

        val mean = sum / count
        val variance = squaredSum / count - mean * mean
        assertTrue(abs(mean - 1.0) < 0.04, "mean=$mean")
        assertTrue(abs(variance - 1.0) < 0.08, "variance=$variance")
    }

    @Test
    fun `nextNormal matches mean and variance within slack`() {
        val rng = Random(1)
        val n = 20_000
        var s = 0.0
        var ss = 0.0
        repeat(n) {
            val x = rng.nextNormal(2.0, 0.5)
            s += x
            ss += x * x
        }
        val mean = s / n
        val variance = ss / n - mean * mean
        assertTrue(abs(mean - 2.0) < 0.02, "mean=$mean")
        assertTrue(abs(variance - 0.25) < 0.02, "var=$variance")
    }

    @Test
    fun `nextNormal matches higher moments of standard normal`() {
        val rng = Random(101)
        val n = 50_000
        var s = 0.0
        var ss = 0.0
        var s3 = 0.0
        var s4 = 0.0
        repeat(n) {
            val x = rng.nextNormal()
            s += x
            ss += x * x
            s3 += x * x * x
            s4 += x * x * x * x
        }
        val mean = s / n
        val variance = ss / n - mean * mean
        val skew = s3 / n
        val kurt = s4 / n
        assertTrue(abs(mean) < 0.02, "mean=$mean")
        assertTrue(abs(variance - 1.0) < 0.03, "var=$variance")
        assertTrue(abs(skew) < 0.05, "skew=$skew")
        assertTrue(abs(kurt - 3.0) < 0.2, "kurt=$kurt")
    }

    @Test
    fun `nextNormal tail produces values beyond Ziggurat R boundary`() {
        val rng = Random(3)
        var tailHits = 0
        repeat(100_000) { if (abs(rng.nextNormal()) > 3.5) tailHits++ }
        assertTrue(tailHits in 20..100, "tailHits=$tailHits (expected ~46)")
    }

    @Test
    fun `nextNormal is deterministic given the seed`() {
        val a = Random(123)
        val b = Random(123)
        repeat(50) { assertEquals(a.nextNormal(2.0, 0.5), b.nextNormal(2.0, 0.5)) }
    }

    @Test
    fun `nextGamma alpha=1 fast path matches Exponential moments`() {
        val rng = Random(3)
        val n = 20_000
        var s = 0.0
        var ss = 0.0
        repeat(n) {
            val x = rng.nextGamma(1.0)
            s += x
            ss += x * x
        }
        val mean = s / n
        val variance = ss / n - mean * mean
        assertTrue(abs(mean - 1.0) < 0.03, "mean=$mean")
        assertTrue(abs(variance - 1.0) < 0.08, "var=$variance")
    }

    @Test
    fun `nextGamma small integer alpha matches Erlang moments`() {
        val rng = Random(11)
        val n = 20_000
        var s = 0.0
        var ss = 0.0
        repeat(n) {
            val x = rng.nextGamma(3.0)
            s += x
            ss += x * x
        }
        val mean = s / n
        val variance = ss / n - mean * mean
        assertTrue(abs(mean - 3.0) < 0.1, "mean=$mean")
        assertTrue(abs(variance - 3.0) < 0.2, "var=$variance")
    }

    @Test
    fun `nextGamma general alpha works via Marsaglia-Tsang`() {
        val rng = Random(13)
        val n = 20_000
        val alpha = 7.5
        var s = 0.0
        var ss = 0.0
        repeat(n) {
            val x = rng.nextGamma(alpha)
            s += x
            ss += x * x
        }
        val mean = s / n
        val variance = ss / n - mean * mean
        assertTrue(abs(mean - alpha) < 0.15, "mean=$mean")
        assertTrue(abs(variance - alpha) < 0.5, "var=$variance")
    }

    @Test
    fun `nextGamma small alpha works via Stuart boost`() {
        val rng = Random(17)
        val n = 20_000
        val alpha = 0.4
        var s = 0.0
        var ss = 0.0
        repeat(n) {
            val x = rng.nextGamma(alpha)
            s += x
            ss += x * x
        }
        val mean = s / n
        val variance = ss / n - mean * mean
        assertTrue(abs(mean - alpha) < 0.05, "mean=$mean")
        assertTrue(abs(variance - alpha) < 0.1, "var=$variance")
    }

    @Test
    fun `nextBeta uniform fast path is exactly nextDouble`() {
        val a = Random(99)
        val b = Random(99)
        repeat(100) { assertEquals(a.nextDouble(), b.nextBeta(1.0, 1.0)) }
    }

    @Test
    fun `nextBeta power fast paths match power distribution`() {
        val rng = Random(101)
        val n = 20_000
        var s = 0.0
        repeat(n) { s += rng.nextBeta(3.0, 1.0) }
        assertTrue(abs(s / n - 0.75) < 0.01, "mean=${s / n}")
    }

    @Test
    fun `nextBeta general matches analytic mean`() {
        val rng = Random(2)
        val n = 20_000
        val a = 2.0
        val b = 5.0
        var s = 0.0
        repeat(n) { s += rng.nextBeta(a, b) }
        val expected = a / (a + b)
        assertTrue(abs(s / n - expected) < 0.01, "mean=${s / n}, expected=$expected")
    }

    @Test
    fun `nextGamma rejects bad alpha`() {
        val rng = Random(0)
        assertFailsWith<IllegalArgumentException> { rng.nextGamma(0.0) }
        assertFailsWith<IllegalArgumentException> { rng.nextGamma(-1.0) }
    }

    @Test
    fun `nextBeta rejects bad alpha or beta`() {
        val rng = Random(0)
        assertFailsWith<IllegalArgumentException> { rng.nextBeta(0.0, 1.0) }
        assertFailsWith<IllegalArgumentException> { rng.nextBeta(1.0, 0.0) }
    }
}
