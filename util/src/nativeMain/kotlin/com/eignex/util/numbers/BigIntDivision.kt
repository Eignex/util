@file:Suppress("UndocumentedPublicFunction")

package com.eignex.util.numbers

actual operator fun BigInt.div(other: BigInt): BigInt = divide(other, true, false) { q, _ -> q }
actual operator fun BigInt.rem(other: BigInt): BigInt = divide(other, false, true) { _, r -> r }

internal actual inline fun <T> BigInt.withQuotientAndRemainder(other: BigInt, block: (BigInt, BigInt) -> T): T =
    divide(other, true, true, block)

private inline fun <T> BigInt.divide(
    divisor: BigInt,
    needQuotient: Boolean,
    needRemainder: Boolean,
    block: (BigInt, BigInt) -> T,
): T {
    if (divisor.isZero()) throw ArithmeticException("Division by zero")
    val quotientSign = sign * divisor.sign
    if (divisor.small && divisor.low == 1uL) return block(withSign(quotientSign), BIG_ZERO)
    if (small && divisor.small) {
        val q = if (needQuotient) signed(quotientSign, low / divisor.low) else BIG_ZERO
        val r = if (needRemainder) signed(sign, low % divisor.low) else BIG_ZERO
        return block(q, r)
    }
    val cmp = compareMagnitude(divisor)
    if (cmp < 0) return block(BIG_ZERO, this)
    if (cmp == 0) return block(signed(quotientSign, 1uL), BIG_ZERO)
    if (divisor.small) {
        val quotient = if (needQuotient) IntArray(size - divisor.size + 1) else null
        val remainder = divideByULong(divisor.low, quotient)
        return block(
            if (quotient == null) BIG_ZERO else signed(quotientSign, quotient),
            if (needRemainder) signed(sign, remainder) else BIG_ZERO,
        )
    }

    // Knuth's Algorithm D in base 2^32. Normalize once so the divisor's high bit is set.
    val n = divisor.size
    val shift = divisor.word(n - 1).toInt().countLeadingZeroBits()
    val v = divisor.normalized(shift, n)
    val u = normalized(shift, size + 1)
    val high = v[n - 1].unsigned()
    val second = v[n - 2].unsigned()
    val quotient = if (needQuotient) IntArray(size - n + 1) else null
    for (j in size - n downTo 0) {
        val top = j + n
        val pair = (u[top].unsigned() shl WORD_BITS) or u[top - 1].unsigned()
        var digit = estimateDigit(pair, u[top - 2].unsigned(), high, second)
        if (subtractProduct(u, v, j, digit)) {
            digit--
            addBack(u, v, j)
        }
        if (quotient != null) quotient[j] = digit.toInt()
    }
    val q = if (quotient == null) BIG_ZERO else signed(quotientSign, quotient)
    if (!needRemainder) return block(q, BIG_ZERO)
    for (i in 0 until n) {
        val pair = (u[i + 1].unsigned() shl WORD_BITS) or u[i].unsigned()
        u[i] = (pair shr shift).toInt()
    }
    // Each subtraction consumed its high word. The remaining low n words hold the remainder.
    return block(q, signed(sign, u))
}

private fun BigInt.normalized(shift: Int, length: Int): IntArray {
    val result = IntArray(length)
    var carry = 0uL
    for (i in 0 until size) {
        val value = (word(i) shl shift) or carry
        result[i] = value.toInt()
        carry = value shr WORD_BITS
    }
    if (length > size) result[size] = carry.toInt()
    return result
}

// The dividend exceeds 64 bits and the divisor is nonzero. Stream the dividend a word at a time.
internal fun BigInt.divideByULong(divisor: ULong, quotient: IntArray?): ULong {
    var remainder = 0uL
    if (divisor <= WORD_MASK) {
        for (i in size - 1 downTo 0) {
            val pair = (remainder shl WORD_BITS) or word(i)
            if (quotient != null) quotient[i] = (pair / divisor).toInt()
            remainder = pair % divisor
        }
        return remainder
    }
    val shift = divisor.countLeadingZeroBits()
    val normalized = divisor shl shift
    remainder = word(size - 1)
    for (i in size - 2 downTo 0) {
        val next = word(i)
        val lower = next shl shift
        val pair = (remainder shl shift) or (lower shr WORD_BITS)
        val digit = estimateDigit(pair, lower and WORD_MASK, normalized shr WORD_BITS, normalized and WORD_MASK)
        if (quotient != null) quotient[i] = digit.toInt()
        // The estimate is exact for two words. The remainder fits in 64 bits, so the high terms cancel.
        remainder = ((remainder shl WORD_BITS) or next) - digit * divisor
    }
    return remainder
}

private fun estimateDigit(pair: ULong, next: ULong, high: ULong, second: ULong): ULong {
    var digit = minOf(pair / high, WORD_MASK)
    var remainder = pair - digit * high
    // Use the second divisor word to bound the overestimate to at most one.
    while (remainder <= WORD_MASK && digit * second > (remainder shl WORD_BITS) + next) {
        digit--
        remainder += high
    }
    return digit
}

private fun subtractProduct(u: IntArray, v: IntArray, j: Int, digit: ULong): Boolean {
    var borrow = 0uL
    for (i in v.indices) {
        val product = digit * v[i].unsigned() + borrow
        val difference = u[j + i].unsigned().toLong() - (product and WORD_MASK).toLong()
        u[j + i] = difference.toInt()
        borrow = (product shr WORD_BITS) + if (difference < 0) 1uL else 0uL
    }
    val high = u[j + v.size].unsigned()
    u[j + v.size] = (high - borrow).toInt()
    return high < borrow
}

private fun addBack(u: IntArray, v: IntArray, j: Int) {
    var carry = 0uL
    for (i in v.indices) {
        carry += u[j + i].unsigned() + v[i].unsigned()
        u[j + i] = carry.toInt()
        carry = carry shr WORD_BITS
    }
    u[j + v.size] += carry.toInt()
}
