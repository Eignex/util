package com.eignex.util.numbers

/**
 * Mutable signed 128-bit accumulator represented as `hi * 2^64 + unsigned(lo)`.
 * [overflow] latches on overflow; a result with that flag set is unusable.
 */
class Int128 {
    /** High 64 bits (signed). */
    var hi: Long = 0L
        private set

    /** Low 64 bits, interpreted as unsigned. */
    var lo: Long = 0L
        private set

    /** Latched true when an operation overflows the signed 128-bit range. */
    var overflow: Boolean = false
        private set

    /** Reset to zero and clear [overflow]. */
    fun clear() {
        hi = 0L
        lo = 0L
        overflow = false
    }

    /** Set to the signed 64-bit [v] and clear [overflow]. */
    fun setLong(v: Long) {
        hi = v shr 63
        lo = v
        overflow = false
    }

    /** Copy the value and [overflow] latch of [other] into this accumulator. */
    fun copyFrom(other: Int128) {
        hi = other.hi
        lo = other.lo
        overflow = other.overflow
    }

    internal fun setRaw(high: Long, low: Long) {
        hi = high
        lo = low
        overflow = false
    }

    /** Add the signed 64-bit [v]. */
    fun addLong(v: Long) {
        add128(v shr 63, v)
    }

    /** Subtract the signed 64-bit [v]. */
    fun subtractLong(v: Long) {
        sub128(v shr 63, v)
    }

    /** Add the exact 128-bit product `a · b` of two signed 64-bit integers. */
    fun addProduct(a: Long, b: Long) {
        if (a == 0L || b == 0L) return
        add128(multiplyHigh(a, b), a * b)
    }

    /** Subtract the exact 128-bit product `a · b` of two signed 64-bit integers. */
    fun subtractProduct(a: Long, b: Long) {
        if (a == 0L || b == 0L) return
        sub128(multiplyHigh(a, b), a * b)
    }

    private fun add128(bHi: Long, bLo: Long) {
        val newLo = lo + bLo
        val carry = if (newLo.toULong() < lo.toULong()) 1L else 0L
        val oldHi = hi
        val newHi = oldHi + bHi + carry
        if (((oldHi xor newHi) and (bHi xor newHi)) < 0L) overflow = true
        lo = newLo
        hi = newHi
    }

    // Subtract directly: the minimum signed value has no representable negation.
    private fun sub128(bHi: Long, bLo: Long) {
        val newLo = lo - bLo
        val borrow = if (lo.toULong() < bLo.toULong()) 1L else 0L
        val oldHi = hi
        val newHi = oldHi - bHi - borrow
        if (((oldHi xor bHi) and (oldHi xor newHi)) < 0L) overflow = true
        lo = newLo
        hi = newHi
    }

    /** Add another 128-bit value (propagating its [overflow] latch). */
    fun add(other: Int128) {
        add128(other.hi, other.lo)
        if (other.overflow) overflow = true
    }

    /** Subtract another 128-bit value (propagating its [overflow] latch). */
    fun subtract(other: Int128) {
        sub128(other.hi, other.lo)
        if (other.overflow) overflow = true
    }

    /** An independent copy of this value (including the [overflow] latch). */
    fun copy(): Int128 = Int128().also {
        it.hi = hi
        it.lo = lo
        it.overflow = overflow
    }

    /** True when the value is non-negative and [overflow] is false. */
    fun isNonNegative(): Boolean = !overflow && hi >= 0L

    /** Multiply by `2^bits` in place ([bits] in `0..62`), latching [overflow] on signed-128 overflow. */
    fun shiftLeft(bits: Int) {
        require(bits in 0..62) { "shift out of range: $bits" }
        if (bits == 0 || overflow) return
        val ulo = lo.toULong()
        val newLo = (ulo shl bits).toLong()
        val newHi = (hi shl bits) or (ulo shr (64 - bits)).toLong()
        // No overflow iff the bits shifted off the top of `hi` were a pure sign extension of the result.
        if ((hi shr (64 - bits)) != (newHi shr 63)) overflow = true
        hi = newHi
        lo = newLo
    }

    /** True when the value fits a signed 64-bit `Long` (and [overflow] never latched). */
    fun fitsLong(): Boolean = !overflow && hi == (lo shr 63)

    /** The value as a `Long`; valid only when [fitsLong]. */
    fun toLong(): Long = lo

    /** `-1`, `0`, or `1` as this value is negative, zero, or positive; valid only when [overflow] is false. */
    fun signum(): Int = when {
        hi < 0L -> -1
        hi == 0L && lo == 0L -> 0
        else -> 1
    }

    /**
     * The exact value as a [BigInt].
     *
     * @throws ArithmeticException when [overflow] is true.
     */
    fun toBigInt(): BigInt {
        if (overflow) throw ArithmeticException("Int128 overflow")
        if (fitsLong()) return bigIntOf(lo)
        return rawInt128ToBigInt(hi, lo)
    }

    /**
     * The [Double] nearest to this value, ties to even, or [Double.NaN] when [overflow] is true.
     */
    fun toDouble(): Double {
        if (overflow) return Double.NaN
        if (fitsLong()) return lo.toDouble()
        val negative = hi < 0L
        val uHi: ULong
        val uLo: ULong
        if (negative) {
            uLo = 0uL - lo.toULong()
            val borrow = if (lo != 0L) 1uL else 0uL
            uHi = hi.toULong().inv() + (1uL - borrow)
        } else {
            uLo = lo.toULong()
            uHi = hi.toULong()
        }
        if (uHi == 0uL) {
            val mag = uLo.toDouble()
            return if (negative) -mag else mag
        }
        val bits = 128 - uHi.countLeadingZeroBits()
        val shift = bits - 53
        var significand: ULong
        val roundBit: Boolean
        val sticky: Boolean
        if (shift >= 64) {
            val k = shift - 64
            significand = uHi shr k
            roundBit = if (k == 0) (uLo shr 63) != 0uL else ((uHi shr (k - 1)) and 1uL) != 0uL
            sticky = if (k == 0) {
                (uLo shl 1) != 0uL
            } else {
                uLo != 0uL || (k > 1 && (uHi shl (65 - k)) != 0uL)
            }
        } else {
            significand = (uHi shl (64 - shift)) or (uLo shr shift)
            roundBit = ((uLo shr (shift - 1)) and 1uL) != 0uL
            sticky = (uLo shl (65 - shift)) != 0uL
        }
        var exponent = bits - 1
        if (roundBit && (sticky || (significand and 1uL) != 0uL)) {
            significand++
            if (significand == (1uL shl 53)) {
                significand = significand shr 1
                exponent++
            }
        }
        val signBits = if (negative) Long.MIN_VALUE else 0L
        val ieeeBits = ((exponent + 1023).toLong() shl 52) + (significand.toLong() - (1L shl 52))
        return Double.fromBits(signBits or ieeeBits)
    }

    /**
     * `⌈ value / 2^k ⌉` as a `Long`, or null when [overflow] is true or the quotient does not fit.
     * [k] must be in `0..62`.
     */
    fun ceilDivPow2(k: Int): Long? {
        if (overflow) return null
        require(k in 0..62) { "shift out of range: $k" }
        if (k == 0) return if (fitsLong()) lo else null
        // Negate to (nHi, nLo), arithmetic-shift right by k (floor of the negated value), negate back.
        val nLo = 0uL - lo.toULong()
        val borrow = if (lo != 0L) 1uL else 0uL
        val nHi = hi.toULong().inv() + (1uL - borrow)
        val shLo = ((nLo shr k) or (nHi shl (64 - k))).toLong()
        val shHi = nHi.toLong() shr k
        // The negated quotient may be 2^63 even though the result fits Long.MIN_VALUE.
        if (shHi == 0L && shLo == Long.MIN_VALUE) return Long.MIN_VALUE
        if (shHi != (shLo shr 63)) return null
        if (shLo == Long.MIN_VALUE) return null
        return -shLo
    }

    /**
     * The exact quotient `value / d` as a `Long`, or null when [overflow] is true, [d] is zero,
     * the remainder is nonzero, or the quotient does not fit.
     */
    fun divExactByLong(d: Long): Long? {
        if (overflow || d == 0L) return null
        val negResult = (hi < 0L) != (d < 0L)
        val dd = if (d < 0L) 0uL - d.toULong() else d.toULong()
        return divideMagnitude(dd) { qLo, rem ->
            if (rem != 0uL) return null
            if (negResult) {
                when {
                    qLo <= Long.MAX_VALUE.toULong() -> -(qLo.toLong())
                    qLo == Long.MAX_VALUE.toULong() + 1uL -> Long.MIN_VALUE
                    else -> null
                }
            } else {
                if (qLo <= Long.MAX_VALUE.toULong()) qLo.toLong() else null
            }
        }
    }

    /**
     * `⌊ value / d ⌋` for a positive divisor [d], as a `Long`, or null when [overflow] is true
     * or the quotient does not fit.
     */
    fun floorDivPositive(d: Long): Long? {
        require(d > 0L) { "divisor must be positive: $d" }
        if (overflow) return null
        if (fitsLong()) return lo.floorDiv(d)
        val negative = hi < 0L
        return divideMagnitude(d.toULong()) { qLo, rem ->
            if (!negative) return if (qLo <= Long.MAX_VALUE.toULong()) qLo.toLong() else null
            if (qLo > Long.MAX_VALUE.toULong() + 1uL) return null
            // Floor of a negative dividend rounds the magnitude up when there is a remainder.
            val mag = if (rem == 0uL) qLo else qLo + 1uL
            when {
                mag <= Long.MAX_VALUE.toULong() -> -(mag.toLong())
                mag == Long.MAX_VALUE.toULong() + 1uL -> Long.MIN_VALUE
                else -> null
            }
        }
    }

    // Divide the unsigned magnitude by a divisor in 1..2^63. Inline the rounding policy
    // so quotient and remainder stay primitive and no intermediate result object is needed.
    private inline fun divideMagnitude(d: ULong, result: (quotient: ULong, remainder: ULong) -> Long?): Long? {
        val uLo: ULong
        val uHi: ULong
        if (hi < 0L) {
            uLo = 0uL - lo.toULong()
            val borrow = if (lo != 0L) 1uL else 0uL
            uHi = hi.toULong().inv() + (1uL - borrow)
        } else {
            uLo = lo.toULong()
            uHi = hi.toULong()
        }
        // A nonzero high quotient word cannot fit either signed result. Otherwise the
        // high dividend word is already the remainder before dividing the low word.
        if (uHi >= d) return null
        if (uHi == 0uL) return result(uLo / d, uLo % d)
        var qLo = 0uL
        var rem = uHi
        for (bit in 63 downTo 0) {
            // rem < d ≤ 2⁶³ (the magnitude of Long.MIN_VALUE), so the shift keeps rem below 2⁶⁴.
            rem = (rem shl 1) or ((uLo shr bit) and 1uL)
            if (rem >= d) {
                rem -= d
                qLo = qLo or (1uL shl bit)
            }
        }
        return result(qLo, rem)
    }
}

// Signed high word of a 64 × 64 product. Only the high halves carry signs.
// Split the two middle terms so their sum never needs more than 64 bits.
internal fun multiplyHigh(a: Long, b: Long): Long {
    val mask = 0xFFFF_FFFFL
    val aHi = a shr 32
    val aLo = a and mask
    val bHi = b shr 32
    val bLo = b and mask
    val first = aHi * bLo + ((aLo * bLo) ushr 32)
    val second = aLo * bHi + (first and mask)
    return aHi * bHi + (first shr 32) + (second shr 32)
}
