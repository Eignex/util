@file:Suppress("UndocumentedPublicFunction")

package com.eignex.util.numbers

// Tuned on Linux x86-64 Kotlin/Native; wide operands switch to Karatsuba to avoid O(n^2) growth.
internal const val KARATSUBA_THRESHOLD = 40
internal const val KARATSUBA_SQUARE_THRESHOLD = 64
private const val SQUARE_EQUALITY_CHECK_THRESHOLD = 32

actual operator fun BigInt.times(other: BigInt): BigInt {
    val resultSign = sign * other.sign
    if (resultSign == 0) return BIG_ZERO
    if (small && low == 1uL) return other.withSign(resultSign)
    if (other.small && other.low == 1uL) return withSign(resultSign)
    if (small && other.small) return multiplySmall(resultSign, low, other.low)
    if (small) return multiplyWideBySmall(resultSign, checkNotNull(other.wide), low)
    if (other.small) return multiplyWideBySmall(resultSign, checkNotNull(wide), other.low)
    val a = checkNotNull(wide)
    val b = checkNotNull(other.wide)
    if (a.size > Int.MAX_VALUE - b.size) throw ArithmeticException("BigInt too large")
    if (isSameMagnitude(a, b)) return signed(resultSign, squareWords(a))
    return signed(resultSign, multiplyWords(a, b))
}

private fun multiplySmall(resultSign: Int, a: ULong, b: ULong): BigInt {
    val lo = a * b
    if (a <= ULong.MAX_VALUE / b) return signed(resultSign, lo)
    // Convert the signed high half to unsigned by restoring the sign-extension terms.
    val hi = multiplyHigh(a.toLong(), b.toLong()).toULong() +
        (if (a.toLong() < 0) b else 0uL) + (if (b.toLong() < 0) a else 0uL)
    return signed(resultSign, hi, lo)
}

private fun multiplyWideBySmall(resultSign: Int, a: IntArray, b: ULong): BigInt {
    if (b <= WORD_MASK) {
        val result = IntArray(a.size + 1)
        var carry = 0uL
        for (i in a.indices) {
            carry += a[i].unsigned() * b
            result[i] = carry.toInt()
            carry = carry shr WORD_BITS
        }
        result[a.size] = carry.toInt()
        return signed(resultSign, result)
    }
    val result = IntArray(a.size + 2)
    val b0 = b and WORD_MASK
    val b1 = b shr WORD_BITS
    var carry = 0uL
    for (i in a.indices) {
        carry += a[i].unsigned() * b0
        result[i] = carry.toInt()
        carry = carry shr WORD_BITS
    }
    result[a.size] = carry.toInt()
    carry = 0uL
    for (i in a.indices) {
        carry += a[i].unsigned() * b1 + result[i + 1].unsigned()
        result[i + 1] = carry.toInt()
        carry = carry shr WORD_BITS
    }
    result[a.size + 1] = carry.toInt()
    return signed(resultSign, result)
}

private fun isSameMagnitude(a: IntArray, b: IntArray): Boolean {
    if (a === b) return true
    if (a.size != b.size || a.size < SQUARE_EQUALITY_CHECK_THRESHOLD) return false
    return a[0] == b[0] && a[a.lastIndex] == b[b.lastIndex] && a.contentEquals(b)
}

private fun squareWords(a: IntArray): IntArray {
    val out = IntArray(a.size * 2)
    if (a.size < KARATSUBA_SQUARE_THRESHOLD) {
        squareSchoolbook(a, 0, a.size, out, 0)
    } else {
        ScratchBuffer(squareScratchSize(a.size)).square(a, packSpan(0, a.size), out, 0)
    }
    return out
}

private fun multiplyWords(a: IntArray, b: IntArray): IntArray {
    val out = IntArray(a.size + b.size)
    if (minOf(a.size, b.size) < KARATSUBA_THRESHOLD) {
        mulSchoolbook(a, packSpan(0, a.size), b, packSpan(0, b.size), out, 0)
    } else {
        ScratchBuffer(mulScratchSize(a.size, b.size)).mul(a, packSpan(0, a.size), b, packSpan(0, b.size), out, 0)
    }
    return out
}

private fun packSpan(offset: Int, length: Int): Long =
    (offset.toLong() shl WORD_BITS) or (length.toLong() and 0xffff_ffffL)

private fun spanOffset(span: Long): Int = (span ushr WORD_BITS).toInt()
private fun spanLength(span: Long): Int = span.toInt()

private class ScratchBuffer(capacity: Int) {
    val data = IntArray(capacity)
    private var top = 0

    private fun alloc(size: Int): Int {
        val offset = top
        top += size
        return offset
    }

    fun mul(a: IntArray, aSpan: Long, b: IntArray, bSpan: Long, out: IntArray, outOff: Int) {
        if (spanLength(aSpan) < spanLength(bSpan)) {
            mul(b, bSpan, a, aSpan, out, outOff)
            return
        }
        val aLen = spanLength(aSpan)
        val bLen = spanLength(bSpan)
        if (bLen < KARATSUBA_THRESHOLD) {
            mulSchoolbook(a, aSpan, b, bSpan, out, outOff)
            return
        }
        if (aLen >= bLen * 2) {
            mulChunked(a, aSpan, b, bSpan, out, outOff)
            return
        }
        mulKaratsuba(a, aSpan, b, bSpan, out, outOff)
    }

    // Split unbalanced operands into bLen-sized blocks so each subproduct stays balanced.
    private fun mulChunked(a: IntArray, aSpan: Long, b: IntArray, bSpan: Long, out: IntArray, outOff: Int) {
        val aOff = spanOffset(aSpan)
        val aLen = spanLength(aSpan)
        val bLen = spanLength(bSpan)
        val firstLen = trimmedLength(a, aOff, bLen)
        if (firstLen == 0) {
            out.fill(0, outOff, outOff + bLen * 2)
        } else {
            mul(a, packSpan(aOff, firstLen), b, bSpan, out, outOff)
            if (firstLen < bLen) out.fill(0, outOff + firstLen + bLen, outOff + bLen * 2)
        }
        var pos = bLen
        while (pos < aLen) {
            val chunk = minOf(bLen, aLen - pos)
            val cLen = trimmedLength(a, aOff + pos, chunk)
            if (cLen == 0) {
                out.fill(0, outOff + pos + bLen, outOff + pos + bLen + chunk)
            } else {
                val mark = top
                val prodLen = cLen + bLen
                val prodOff = alloc(prodLen)
                mul(a, packSpan(aOff + pos, cLen), b, bSpan, data, prodOff)
                addChunkInto(out, outOff + pos, bLen, data, packSpan(prodOff, prodLen))
                if (cLen < chunk) out.fill(0, outOff + pos + prodLen, outOff + pos + bLen + chunk)
                top = mark
            }
            pos += bLen
        }
    }

    private fun mulKaratsuba(a: IntArray, aSpan: Long, b: IntArray, bSpan: Long, out: IntArray, outOff: Int) {
        val aOff = spanOffset(aSpan)
        val aLen = spanLength(aSpan)
        val bOff = spanOffset(bSpan)
        val bLen = spanLength(bSpan)
        val half = aLen ushr 1
        val a0Len = trimmedLength(a, aOff, half)
        val b0Len = trimmedLength(b, bOff, half)
        val a1Len = aLen - half
        val b1Len = bLen - half
        val z0Span = half * 2
        if (a0Len == 0 || b0Len == 0) {
            out.fill(0, outOff, outOff + z0Span)
        } else {
            mul(a, packSpan(aOff, a0Len), b, packSpan(bOff, b0Len), out, outOff)
            if (a0Len + b0Len < z0Span) out.fill(0, outOff + a0Len + b0Len, outOff + z0Span)
        }
        mul(a, packSpan(aOff + half, a1Len), b, packSpan(bOff + half, b1Len), out, outOff + z0Span)

        val mark = top
        val saOff = alloc(a1Len + 1)
        val sbOff = alloc(maxOf(b0Len, b1Len) + 1)
        val saLen = addSlices(a, packSpan(aOff, a0Len), a, packSpan(aOff + half, a1Len), data, saOff)
        val sbLen = addSlices(b, packSpan(bOff, b0Len), b, packSpan(bOff + half, b1Len), data, sbOff)
        val pLen = saLen + sbLen
        val pOff = alloc(pLen)
        mul(data, packSpan(saOff, saLen), data, packSpan(sbOff, sbLen), data, pOff)

        val z0Len = trimmedLength(out, outOff, z0Span)
        if (z0Len > 0) subtractInPlace(data, pOff, out, packSpan(outOff, z0Len))
        val z2Len = trimmedLength(out, outOff + z0Span, a1Len + b1Len)
        if (z2Len > 0) subtractInPlace(data, pOff, out, packSpan(outOff + z0Span, z2Len))
        val z1Len = trimmedLength(data, pOff, pLen)
        if (z1Len > 0) addInPlace(out, outOff + half, data, packSpan(pOff, z1Len))
        top = mark
    }

    fun square(a: IntArray, aSpan: Long, out: IntArray, outOff: Int) {
        val len = spanLength(aSpan)
        if (len < KARATSUBA_SQUARE_THRESHOLD) {
            squareSchoolbook(a, spanOffset(aSpan), len, out, outOff)
            return
        }
        val aOff = spanOffset(aSpan)
        val half = len ushr 1
        val a0Len = trimmedLength(a, aOff, half)
        val a1Len = len - half
        val z0Span = half * 2
        if (a0Len == 0) {
            out.fill(0, outOff, outOff + z0Span)
        } else {
            square(a, packSpan(aOff, a0Len), out, outOff)
            if (a0Len * 2 < z0Span) out.fill(0, outOff + a0Len * 2, outOff + z0Span)
        }
        square(a, packSpan(aOff + half, a1Len), out, outOff + z0Span)

        val mark = top
        val sOff = alloc(a1Len + 1)
        val sLen = addSlices(a, packSpan(aOff, a0Len), a, packSpan(aOff + half, a1Len), data, sOff)
        val pLen = sLen * 2
        val pOff = alloc(pLen)
        square(data, packSpan(sOff, sLen), data, pOff)

        val z0Len = trimmedLength(out, outOff, z0Span)
        if (z0Len > 0) subtractInPlace(data, pOff, out, packSpan(outOff, z0Len))
        val z2Len = trimmedLength(out, outOff + z0Span, a1Len * 2)
        if (z2Len > 0) subtractInPlace(data, pOff, out, packSpan(outOff + z0Span, z2Len))
        val z1Len = trimmedLength(data, pOff, pLen)
        if (z1Len > 0) addInPlace(out, outOff + half, data, packSpan(pOff, z1Len))
        top = mark
    }
}

private fun mulScratchSize(aLen: Int, bLen: Int): Int {
    var hi = maxOf(aLen, bLen)
    val lo = minOf(aLen, bLen)
    if (lo < KARATSUBA_THRESHOLD) return 0
    var total = 0
    if (hi >= lo * 2) {
        total += lo * 2
        hi = lo
    }
    while (hi >= KARATSUBA_THRESHOLD) {
        val next = ((hi + 1) ushr 1) + 1
        total += next * 4
        hi = next
    }
    return total
}

private fun squareScratchSize(len: Int): Int {
    var n = len
    var total = 0
    while (n >= KARATSUBA_SQUARE_THRESHOLD) {
        val next = ((n + 1) ushr 1) + 1
        total += next * 3
        n = next
    }
    return total
}

private fun trimmedLength(a: IntArray, off: Int, len: Int): Int {
    var n = len
    while (n > 0 && a[off + n - 1] == 0) n--
    return n
}

private fun mulSchoolbook(a: IntArray, aSpan: Long, b: IntArray, bSpan: Long, out: IntArray, outOff: Int) {
    val swap = spanLength(aSpan) > spanLength(bSpan)
    val x = if (swap) b else a
    val xOff = if (swap) spanOffset(bSpan) else spanOffset(aSpan)
    val xLen = if (swap) spanLength(bSpan) else spanLength(aSpan)
    val y = if (swap) a else b
    val yOff = if (swap) spanOffset(aSpan) else spanOffset(bSpan)
    val yLen = if (swap) spanLength(aSpan) else spanLength(bSpan)
    if (xLen == 0 || yLen == 0) {
        out.fill(0, outOff, outOff + xLen + yLen)
        return
    }
    val x0 = x[xOff].unsigned()
    if (x0 == 0uL) {
        out.fill(0, outOff, outOff + yLen + 1)
    } else {
        var carry = 0uL
        for (j in 0 until yLen) {
            carry += x0 * y[yOff + j].unsigned()
            out[outOff + j] = carry.toInt()
            carry = carry shr WORD_BITS
        }
        out[outOff + yLen] = carry.toInt()
    }
    for (i in 1 until xLen) {
        val xi = x[xOff + i].unsigned()
        val base = outOff + i
        if (xi == 0uL) {
            out[base + yLen] = 0
            continue
        }
        var carry = 0uL
        // (base - 1)^2 + 2 * (base - 1) fits exactly in an unsigned double word.
        for (j in 0 until yLen) {
            carry += xi * y[yOff + j].unsigned() + out[base + j].unsigned()
            out[base + j] = carry.toInt()
            carry = carry shr WORD_BITS
        }
        out[base + yLen] = carry.toInt()
    }
}

private fun squareSchoolbook(a: IntArray, aOff: Int, len: Int, out: IntArray, outOff: Int) {
    out.fill(0, outOff, outOff + len * 2)
    for (i in 0 until len - 1) {
        val ai = a[aOff + i].unsigned()
        if (ai == 0uL) continue
        var carry = 0uL
        val base = outOff + i
        for (j in i + 1 until len) {
            carry += ai * a[aOff + j].unsigned() + out[base + j].unsigned()
            out[base + j] = carry.toInt()
            carry = carry shr WORD_BITS
        }
        out[base + len] = carry.toInt()
    }
    // Double the off-diagonal sum and add the diagonal squares in a single carry pass.
    var carry = 0uL
    for (i in 0 until len) {
        val ai = a[aOff + i].unsigned()
        val sq = ai * ai
        val k = outOff + (i shl 1)
        val lo = (out[k].unsigned() shl 1) + (sq and WORD_MASK) + carry
        out[k] = lo.toInt()
        val hi = (out[k + 1].unsigned() shl 1) + (sq shr WORD_BITS) + (lo shr WORD_BITS)
        out[k + 1] = hi.toInt()
        carry = hi shr WORD_BITS
    }
}

private fun addSlices(a: IntArray, aSpan: Long, b: IntArray, bSpan: Long, out: IntArray, outOff: Int): Int {
    val swap = spanLength(aSpan) < spanLength(bSpan)
    val x = if (swap) b else a
    val xOff = if (swap) spanOffset(bSpan) else spanOffset(aSpan)
    val xLen = if (swap) spanLength(bSpan) else spanLength(aSpan)
    val y = if (swap) a else b
    val yOff = if (swap) spanOffset(aSpan) else spanOffset(bSpan)
    val yLen = if (swap) spanLength(aSpan) else spanLength(bSpan)
    var carry = 0uL
    for (i in 0 until yLen) {
        carry += x[xOff + i].unsigned() + y[yOff + i].unsigned()
        out[outOff + i] = carry.toInt()
        carry = carry shr WORD_BITS
    }
    for (i in yLen until xLen) {
        carry += x[xOff + i].unsigned()
        out[outOff + i] = carry.toInt()
        carry = carry shr WORD_BITS
    }
    return if (carry != 0uL) {
        out[outOff + xLen] = carry.toInt()
        xLen + 1
    } else {
        trimmedLength(out, outOff, xLen)
    }
}

private fun addInPlace(target: IntArray, targetOff: Int, addend: IntArray, addendSpan: Long) {
    val addOff = spanOffset(addendSpan)
    val addLen = spanLength(addendSpan)
    var carry = 0uL
    for (i in 0 until addLen) {
        carry += target[targetOff + i].unsigned() + addend[addOff + i].unsigned()
        target[targetOff + i] = carry.toInt()
        carry = carry shr WORD_BITS
    }
    var i = addLen
    while (carry != 0uL) {
        carry += target[targetOff + i].unsigned()
        target[targetOff + i] = carry.toInt()
        carry = carry shr WORD_BITS
        i++
    }
}

private fun addChunkInto(out: IntArray, outOff: Int, overlapLen: Int, prod: IntArray, prodSpan: Long) {
    val prodOff = spanOffset(prodSpan)
    val prodLen = spanLength(prodSpan)
    var carry = 0uL
    for (i in 0 until overlapLen) {
        carry += out[outOff + i].unsigned() + prod[prodOff + i].unsigned()
        out[outOff + i] = carry.toInt()
        carry = carry shr WORD_BITS
    }
    for (i in overlapLen until prodLen) {
        carry += prod[prodOff + i].unsigned()
        out[outOff + i] = carry.toInt()
        carry = carry shr WORD_BITS
    }
}

private fun subtractInPlace(target: IntArray, targetOff: Int, sub: IntArray, subSpan: Long) {
    val subOff = spanOffset(subSpan)
    val subLen = spanLength(subSpan)
    var borrow = 0L
    for (i in 0 until subLen) {
        val diff = target[targetOff + i].unsigned().toLong() - sub[subOff + i].unsigned().toLong() + borrow
        target[targetOff + i] = diff.toInt()
        borrow = diff shr WORD_BITS
    }
    var i = subLen
    while (borrow != 0L) {
        val diff = target[targetOff + i].unsigned().toLong() + borrow
        target[targetOff + i] = diff.toInt()
        borrow = diff shr WORD_BITS
        i++
    }
}
