@file:Suppress("UndocumentedPublicFunction")

package com.eignex.util.numbers

actual fun BigInt.gcd(other: BigInt): BigInt {
    if (small && other.small) return bigIntOf(wordGcd(low, other.low))
    if (this === other || (low == other.low && compareMagnitude(other) == 0)) return abs()
    var a = if (size >= other.size) this else other
    var b = if (size >= other.size) other else this
    // A wider dividend can be an exact multiple. Reduce it before allocating subtraction buffers.
    while (!b.small && a.size > 4 && a.size > b.size) {
        val remainder = a % b
        a = b
        b = remainder
    }
    if (b.small) return a.gcdSmall(b)
    return if (a.size <= 4) gcd128(a.highWord(), a.low, b.highWord(), b.low) else binaryGcd(a, b)
}

private fun BigInt.gcdSmall(other: BigInt): BigInt {
    if (other.isZero()) return abs()
    if (other.low == 1uL) return BIG_ONE
    return bigIntOf(wordGcd(other.low, divideByULong(other.low, null)))
}

private fun wordGcd(a: ULong, b: ULong): ULong {
    var x = a
    var y = b
    while (y != 0uL) {
        val remainder = x % y
        x = y
        y = remainder
    }
    return x
}

// Both inputs are nonzero. Keep the odd parts in two private buffers throughout Stein's algorithm.
private fun binaryGcd(a: BigInt, b: BigInt): BigInt {
    val x = GcdMagnitude(a)
    val y = GcdMagnitude(b)
    val shift = minOf(x.stripZeros(), y.stripZeros())
    while (x.size > 4 || y.size > 4) {
        val cmp = x.compareTo(y)
        when {
            cmp > 0 -> x.subtractOdd(y)
            cmp < 0 -> y.subtractOdd(x)
            else -> return x.finish() shl shift
        }
    }
    return gcd128(x.high(), x.low(), y.high(), y.low()) shl shift
}

private class GcdMagnitude(value: BigInt) {
    private val words = IntArray(value.size) { value.word(it).toInt() }
    var size = words.size
        private set

    fun low(): ULong = words[0].unsigned() or (words[1].unsigned() shl WORD_BITS)

    fun high(): ULong = when (size) {
        4 -> words[2].unsigned() or (words[3].unsigned() shl WORD_BITS)
        3 -> words[2].unsigned()
        else -> 0uL
    }

    fun finish(): BigInt = signed(1, words)

    fun compareTo(other: GcdMagnitude): Int {
        if (size != other.size) return size.compareTo(other.size)
        for (i in size - 1 downTo 0) {
            val cmp = words[i].toUInt().compareTo(other.words[i].toUInt())
            if (cmp != 0) return cmp
        }
        return 0
    }

    // Subtract the smaller odd magnitude and divide out all powers of two.
    fun subtractOdd(other: GcdMagnitude) {
        var borrow = 0L
        for (i in 0 until size) {
            val sub = if (i < other.size) other.words[i].unsigned() else 0uL
            val digit = words[i].unsigned().toLong() + borrow - sub.toLong()
            words[i] = digit.toInt()
            borrow = digit shr WORD_BITS
        }
        stripZeros()
    }

    fun stripZeros(): Int {
        var first = 0
        while (words[first] == 0) first++
        val bits = words[first].countTrailingZeroBits()
        if (first == 0 && bits == 0) return 0
        val used = size - first
        for (i in 0 until used) {
            val high = if (i + 1 < used) words[i + first + 1].unsigned() else 0uL
            val pair = (high shl WORD_BITS) or words[i + first].unsigned()
            words[i] = (pair shr bits).toInt()
        }
        if (first != 0) words.fill(0, used, size)
        size = used
        while (words[size - 1] == 0) size--
        return first * WORD_BITS + bits
    }
}

private fun BigInt.highWord(): ULong = word(2) or (if (size == 4) word(3) shl WORD_BITS else 0uL)

// Both magnitudes are nonzero. Keep their odd parts in two words until they fit a single word.
private fun gcd128(aHi: ULong, aLo: ULong, bHi: ULong, bLo: ULong): BigInt {
    var xHi = aHi
    var xLo = aLo
    var yHi = bHi
    var yLo = bLo
    val shift = minOf(
        if (xLo != 0uL) xLo.countTrailingZeroBits() else 64 + xHi.countTrailingZeroBits(),
        if (yLo != 0uL) yLo.countTrailingZeroBits() else 64 + yHi.countTrailingZeroBits(),
    )
    while (true) {
        if (xLo == 0uL) {
            xLo = xHi
            xHi = 0uL
        }
        if (yLo == 0uL) {
            yLo = yHi
            yHi = 0uL
        }
        val dx = xLo.countTrailingZeroBits()
        val dy = yLo.countTrailingZeroBits()
        if (dx != 0) {
            xLo = (xLo shr dx) or (xHi shl (64 - dx))
            xHi = xHi shr dx
        }
        if (dy != 0) {
            yLo = (yLo shr dy) or (yHi shl (64 - dy))
            yHi = yHi shr dy
        }
        if (xHi == 0uL && yHi == 0uL) return bigIntOf(wordGcd(xLo, yLo)) shl shift
        if (xHi == yHi && xLo == yLo) return signed(1, xHi, xLo) shl shift
        if (xHi < yHi || (xHi == yHi && xLo < yLo)) {
            yHi = yHi - xHi - if (yLo < xLo) 1uL else 0uL
            yLo -= xLo
        } else {
            xHi = xHi - yHi - if (xLo < yLo) 1uL else 0uL
            xLo -= yLo
        }
    }
}
