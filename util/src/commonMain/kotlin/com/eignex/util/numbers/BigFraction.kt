package com.eignex.util.numbers

import kotlin.concurrent.Volatile

/** Immutable rational number over the multiplatform big integer, normalized with a positive denominator. */
class BigFraction private constructor(
    private val smallNum: Long,
    private val smallDen: Long,
) {
    // Every reduced pair that fits is stored as Longs. A zero denominator tags the wide representation.
    private val compact: Boolean get() = smallDen != 0L

    // Wide values supply both fields at construction. For compact values, publish each conversion
    // on first use. Concurrent readers may compute the same immutable value independently.
    @Volatile
    private var bigNum: BigInt? = null

    @Volatile
    private var bigDen: BigInt? = null

    private constructor(num: BigInt, den: BigInt) : this(0L, 0L) {
        bigNum = num
        bigDen = den
    }

    /** The reduced signed numerator. */
    val num: BigInt get() = bigNum ?: bigIntOf(smallNum).also { bigNum = it }

    /** The reduced positive denominator. */
    val den: BigInt get() = bigDen ?: if (smallDen == 1L) BIG_ONE else bigIntOf(smallDen).also { bigDen = it }

    /** Whether this fraction is zero. */
    val isZero: Boolean get() = compact && smallNum == 0L

    /** Whether this fraction is an integer (denominator equal to 1). */
    val isInteger: Boolean get() = if (compact) smallDen == 1L else den.isOne

    /** Returns the bit length of the reduced numerator's magnitude, or `0` for zero. */
    fun numeratorBitLength(): Int = if (compact) longMagnitudeBitLength(smallNum) else num.magnitudeBitLength()

    /** Returns the bit length of the reduced denominator. */
    fun denominatorBitLength(): Int = if (compact) longMagnitudeBitLength(smallDen) else den.magnitudeBitLength()

    /** Returns the larger of [numeratorBitLength] and [denominatorBitLength]. */
    fun maxBitLength(): Int = maxOf(numeratorBitLength(), denominatorBitLength())

    /** Returns the reduced numerator as a [Long], or `null` if it falls outside the [Long] range. */
    fun numeratorLongOrNull(): Long? = if (compact) smallNum else if (num.fitsLong()) num.toLong() else null

    /** Returns the reduced denominator as a [Long], or `null` if it falls outside the [Long] range. */
    fun denominatorLongOrNull(): Long? = if (compact) smallDen else if (den.fitsLong()) den.toLong() else null

    /** Returns the exact integer value, or null for a non-integer or a value outside the Long range. */
    fun toLongExactOrNull(): Long? = if (smallDen == 1L) smallNum else null

    /** The sign of this fraction: `-1`, `0`, or `1`. */
    fun signum(): Int = if (compact) smallNum.compareTo(0L) else num.signum()

    /** Returns the additive inverse of this fraction. */
    fun negated(): BigFraction {
        if (isZero) return this
        if (compact && smallNum != Long.MIN_VALUE) return BigFraction(-smallNum, smallDen)
        return reduced(-num, den)
    }

    /** Returns the greatest integer less than or equal to this fraction. */
    fun floorInteger(): BigInt {
        if (compact) {
            if (smallDen == 1L) return num
            val quotient = smallNum / smallDen
            return bigIntOf(if (smallNum < 0) quotient - 1 else quotient)
        }
        val num = num
        val den = den
        if (den.isOne) return num
        // A reduced fraction with denominator greater than one cannot divide evenly.
        val quotient = num / den
        return if (num.signum() < 0) quotient - BIG_ONE else quotient
    }

    /** Returns the least integer greater than or equal to this fraction. */
    fun ceilInteger(): BigInt {
        if (compact) {
            if (smallDen == 1L) return num
            val quotient = smallNum / smallDen
            return bigIntOf(if (smallNum > 0) quotient + 1 else quotient)
        }
        val num = num
        val den = den
        if (den.isOne) return num
        // A reduced fraction with denominator greater than one cannot divide evenly.
        val quotient = num / den
        return if (num.signum() > 0) quotient + BIG_ONE else quotient
    }

    /** Returns the greatest integer less than or equal to this fraction as a [Long], or `null` if out of range. */
    fun floorLongOrNull(): Long? {
        if (compact) {
            if (smallDen == 1L) return smallNum
            val quotient = smallNum / smallDen
            return if (smallNum < 0) quotient - 1 else quotient
        }
        val result = floorInteger()
        return if (result.fitsLong()) result.toLong() else null
    }

    /** Returns the least integer greater than or equal to this fraction as a [Long], or `null` if out of range. */
    fun ceilLongOrNull(): Long? {
        if (compact) {
            if (smallDen == 1L) return smallNum
            val quotient = smallNum / smallDen
            return if (smallNum > 0) quotient + 1 else quotient
        }
        val result = ceilInteger()
        return if (result.fitsLong()) result.toLong() else null
    }

    /** Returns the greatest integer less than or equal to this fraction as a [BigFraction]. */
    fun floor(): BigFraction {
        if (isInteger) return this
        if (compact) {
            val quotient = smallNum / smallDen
            return ofLong(if (smallNum < 0) quotient - 1 else quotient)
        }
        return ofInteger(floorInteger())
    }

    /** Returns the least integer greater than or equal to this fraction as a [BigFraction]. */
    fun ceil(): BigFraction {
        if (isInteger) return this
        if (compact) {
            val quotient = smallNum / smallDen
            return ofLong(if (smallNum > 0) quotient + 1 else quotient)
        }
        return ofInteger(ceilInteger())
    }

    /** Returns the nearest [Double], rounding ties to even. */
    fun toDouble(): Double {
        if (compact) {
            if (smallDen == 1L) return smallNum.toDouble()
            // Divide directly only if both conversions are exact, to avoid double rounding.
            if (smallNum in -EXACT_DOUBLE_LIMIT..EXACT_DOUBLE_LIMIT && smallDen <= EXACT_DOUBLE_LIMIT) {
                return smallNum.toDouble() / smallDen.toDouble()
            }
        }
        return wideToDouble()
    }

    // Keep Native's division scratch space off the compact conversion path.
    private fun wideToDouble(): Double {
        val num = num
        val den = den
        if (den.isOne) return num.toDouble()
        val numeratorBits = num.magnitudeBitLength()
        val denominatorBits = den.magnitudeBitLength()
        val sign = if (num.signum() < 0) Long.MIN_VALUE else 0L
        var exponent = numeratorBits - denominatorBits
        if (exponent > 1024) return Double.fromBits(sign or 0x7ff0000000000000L)
        if (exponent < -1075) return Double.fromBits(sign)
        val magnitude = num.abs()
        val belowPower = if (exponent >= 0) magnitude < (den shl exponent)
        else (magnitude shl -exponent) < den
        if (belowPower) exponent--
        if (exponent > 1023) return Double.fromBits(sign or 0x7ff0000000000000L)
        if (exponent < -1075) return Double.fromBits(sign)
        val shift = if (exponent < -1022) 1074 else 52 - exponent
        val scaledNumerator = if (shift >= 0) magnitude shl shift else magnitude
        val scaledDenominator = if (shift >= 0) den else den shl -shift
        var significand = scaledNumerator.withQuotientAndRemainder(scaledDenominator) { quotient, remainder ->
            val bits = quotient.toLong()
            val halfway = (remainder shl 1).compareTo(scaledDenominator)
            if (halfway > 0 || (halfway == 0 && bits and 1L != 0L)) bits + 1 else bits
        }
        if (exponent < -1022) return Double.fromBits(sign or significand)
        if (significand == (1L shl 53)) {
            significand = significand ushr 1
            exponent++
        }
        val bits = ((exponent + 1023).toLong() shl 52) + significand - (1L shl 52)
        return Double.fromBits(sign or bits)
    }

    /** Returns the sum of this fraction and [other]. */
    operator fun plus(other: BigFraction): BigFraction =
        if (isZero) other else sum(other, subtract = false)

    /** Returns this fraction minus [other]. */
    operator fun minus(other: BigFraction): BigFraction =
        if (isZero) other.negated() else sum(other, subtract = true)

    // `num/den ± n/d` for a reduced `n/d`, normalized by Knuth's method (D. E. Knuth, The Art of Computer
    // Programming, Vol. 2, §4.5.1, https://www-cs-faculty.stanford.edu/~knuth/taocp.html): the gcds run on the
    // denominators and their quotient instead of on the full cross products, and vanish when a denominator is 1
    // or the denominators are coprime, since a reduced sum over coprime denominators is already reduced.
    private fun sum(other: BigFraction, subtract: Boolean): BigFraction {
        if (other.isZero) return this
        if (compact && other.compact) compactSum(other, subtract)?.let { return it }
        fun combine(a: BigInt, b: BigInt) = if (subtract) a - b else a + b
        val num = num
        val den = den
        val n = other.num
        val d = other.den
        if (d.isOne) return reduced(combine(num, if (den.isOne) n else n * den), den)
        if (den.isOne) return reduced(combine(num * d, n), d)
        if (den === d || den.compareTo(d) == 0) return of(combine(num, n), den)
        val g = den.gcd(d)
        if (g.isOne) return reduced(combine(num * d, n * den), den * d)
        val dg = d / g
        val t = combine(num * dg, n * (den / g))
        val h = t.gcd(g)
        return if (h.isOne) reduced(t, den * dg) else reduced(t / h, den / h * dg)
    }

    // On overflow, retry from the original operands with BigInt, including when only a temporary was wide.
    private fun compactSum(other: BigFraction, subtract: Boolean): BigFraction? {
        if (smallDen == other.smallDen) {
            val n = if (subtract) checkedSub(smallNum, other.smallNum) { return null }
            else checkedAdd(smallNum, other.smallNum) { return null }
            return normalize(n, smallDen)
        }
        val g = gcdMagnitude(smallDen, other.smallDen).toLong()
        val left = checkedMul(smallNum, other.smallDen / g) { return null }
        val right = checkedMul(other.smallNum, smallDen / g) { return null }
        val n = if (subtract) checkedSub(left, right) { return null } else checkedAdd(left, right) { return null }
        val h = gcdMagnitude(n, g).toLong()
        val d = checkedMul(smallDen / h, other.smallDen / g) { return null }
        return BigFraction(n / h, d)
    }

    /** Returns the product of this fraction and [other], reducing each numerator against the other denominator. */
    operator fun times(other: BigFraction): BigFraction {
        if (isZero || other.isZero) return ZERO
        if (smallDen == 1L && smallNum in -1L..1L) return if (smallNum == 1L) other else other.negated()
        if (other.smallDen == 1L && other.smallNum in -1L..1L) return if (other.smallNum == 1L) this else negated()
        if (compact && other.compact) compactProduct(other)?.let { return it }
        val num = num
        val den = den
        val otherNum = other.num
        val otherDen = other.den
        val g1 = if (den.isOne || otherNum.isUnit) BIG_ONE else otherNum.gcd(den)
        val g2 = if (otherDen.isOne || num.isUnit) BIG_ONE else num.gcd(otherDen)
        val n1 = if (g2.isOne) num else num / g2
        val d2 = if (g2.isOne) otherDen else otherDen / g2
        val n2 = if (g1.isOne) otherNum else otherNum / g1
        val d1 = if (g1.isOne) den else den / g1
        return reduced(n1 * n2, d1 * d2)
    }

    private fun compactProduct(other: BigFraction): BigFraction? {
        val g1 = gcdMagnitude(other.smallNum, smallDen).toLong()
        val g2 = gcdMagnitude(smallNum, other.smallDen).toLong()
        val n = checkedMul(smallNum / g2, other.smallNum / g1) { return null }
        val d = checkedMul(smallDen / g1, other.smallDen / g2) { return null }
        return BigFraction(n, d)
    }

    /** Returns the multiplicative inverse of this non-zero fraction. */
    fun reciprocal(): BigFraction {
        require(!isZero) { "reciprocal of zero" }
        if (compact && smallNum != Long.MIN_VALUE) {
            return if (smallNum < 0) BigFraction(-smallDen, -smallNum) else BigFraction(smallDen, smallNum)
        }
        return if (signum() < 0) reduced(-den, -num) else reduced(den, num)
    }

    /** Compares this fraction with [other]. */
    operator fun compareTo(other: BigFraction): Int {
        val sign = signum()
        val otherSign = other.signum()
        if (sign != otherSign || sign == 0) return sign.compareTo(otherSign)
        if (compact && other.compact) {
            if (smallDen == other.smallDen) return smallNum.compareTo(other.smallNum)
            val left = checkedMul(smallNum, other.smallDen) { return compareProducts(other) }
            val right = checkedMul(other.smallNum, smallDen) { return compareProducts(other) }
            return left.compareTo(right)
        }
        return compareWide(other)
    }

    private fun compareProducts(other: BigFraction): Int {
        val leftHigh = multiplyHigh(smallNum, other.smallDen)
        val rightHigh = multiplyHigh(other.smallNum, smallDen)
        if (leftHigh != rightHigh) return leftHigh.compareTo(rightHigh)
        // Equal signed high words leave the low words to compare as unsigned magnitudes.
        return (smallNum * other.smallDen).toULong().compareTo((other.smallNum * smallDen).toULong())
    }

    private fun compareWide(other: BigFraction): Int {
        val den = den
        val otherDen = other.den
        if (den === otherDen || den.compareTo(otherDen) == 0) return num.compareTo(other.num)
        return (num * otherDen).compareTo(other.num * den)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BigFraction || compact != other.compact) return false
        if (compact) return smallNum == other.smallNum && smallDen == other.smallDen
        return num.compareTo(other.num) == 0 && den.compareTo(other.den) == 0
    }

    override fun hashCode(): Int = num.hashCode() * 31 + den.hashCode()

    override fun toString(): String {
        if (compact) return if (smallDen == 1L) "$smallNum" else "$smallNum/$smallDen"
        return if (den == BIG_ONE) "$num" else "$num/$den"
    }

    /** Factories and constants for exact rational values. */
    companion object {
        private const val EXACT_DOUBLE_LIMIT = 1L shl 53

        /** The additive identity. */
        val ZERO = BigFraction(0L, 1L)

        /** The multiplicative identity. */
        val ONE = BigFraction(1L, 1L)

        /** The additive inverse of [ONE]. */
        val MINUS_ONE = BigFraction(-1L, 1L)

        /** Returns the integer fraction represented by [v]. */
        fun ofLong(v: Long): BigFraction = when (v) {
            0L -> ZERO
            1L -> ONE
            -1L -> MINUS_ONE
            else -> BigFraction(v, 1L)
        }

        // d is positive, so even gcd(Long.MIN_VALUE, d) fits a signed Long.
        private fun normalize(n: Long, d: Long): BigFraction {
            if (n == 0L) return ZERO
            if (d == 1L) return ofLong(n)
            val g = gcdMagnitude(n, d).toLong()
            val nd = d / g
            return if (nd == 1L) ofLong(n / g) else BigFraction(n / g, nd)
        }

        private fun ofInteger(value: BigInt): BigFraction =
            if (value.fitsLong()) ofLong(value.toLong()) else BigFraction(value, BIG_ONE)

        private fun reduced(n: BigInt, d: BigInt): BigFraction =
            if (n.fitsLong() && d.fitsLong()) BigFraction(n.toLong(), d.toLong())
            else BigFraction(n, d)

        /** Returns the normalized fraction [num] / [den]. */
        fun of(num: Long, den: Long): BigFraction {
            require(den != 0L) { "zero denominator" }
            if (num == 0L) return ZERO
            if (den > 0L) return normalize(num, den)
            if (den == Long.MIN_VALUE) {
                if (num == Long.MIN_VALUE) return ONE
                val g = gcdMagnitude(num, den)
                if (g == 1uL) return BigFraction(bigIntOf(-num), BIG_ONE shl 63)
                val d = (0x8000_0000_0000_0000uL / g).toLong()
                return BigFraction(-(num / g.toLong()), d)
            }
            if (num == Long.MIN_VALUE) {
                val d = -den
                val g = gcdMagnitude(num, d)
                if (g == 1uL) return BigFraction(BIG_ONE shl 63, if (d == 1L) BIG_ONE else bigIntOf(d))
                return BigFraction((0x8000_0000_0000_0000uL / g).toLong(), (d.toULong() / g).toLong())
            }
            return normalize(-num, -den)
        }

        /** Returns the normalized fraction [num] / [den]. */
        fun of(num: BigInt, den: BigInt): BigFraction {
            require(!den.isZero()) { "zero denominator" }
            if (num.isZero()) return ZERO
            val negative = den.signum() < 0
            val n = if (negative) -num else num
            val d = if (negative) -den else den
            if (n.fitsLong() && d.fitsLong()) return normalize(n.toLong(), d.toLong())
            if (d.isOne || n.isUnit) return BigFraction(n, d)
            val g = n.gcd(d)
            return if (g.isOne) BigFraction(n, d) else reduced(n / g, d / g)
        }

        /** The exact rational value of a finite double: `v = ±m·2ᵉ` from its IEEE decomposition.
         *  Null for non-finite values. */
        fun ofDouble(v: Double): BigFraction? {
            if (v == 0.0) return ZERO
            if (!v.isFinite()) return null
            val bits = v.toRawBits()
            val expBits = ((bits ushr 52) and 0x7FFL).toInt()
            var m = bits and 0xFFFFFFFFFFFFFL
            var e = if (expBits == 0) {
                -1074
            } else {
                m = m or (1L shl 52)
                expBits - 1075
            }
            val tz = m.countTrailingZeroBits()
            m = m shr tz
            e += tz
            val signed = if (bits < 0L) -m else m
            // The odd significand is coprime to the power-of-two denominator.
            if (e < 0) {
                if (e >= -62) return BigFraction(signed, 1L shl -e)
                return BigFraction(bigIntOf(signed), BIG_ONE shl -e)
            }
            // An arithmetic shift back also admits exactly -2^63. JVM shifts mask the distance.
            if (e < Long.SIZE_BITS && (signed shl e) shr e == signed) return ofLong(signed shl e)
            return BigFraction(bigIntOf(signed) shl e, BIG_ONE)
        }
    }
}

private fun longMagnitudeBitLength(value: Long): Int {
    val magnitude = if (value < 0L) 0uL - value.toULong() else value.toULong()
    return Long.SIZE_BITS - magnitude.countLeadingZeroBits()
}

// Both +1 and -1 have a one-bit magnitude.
private val BigInt.isUnit: Boolean get() = magnitudeBitLength() == 1

private val BigInt.isOne: Boolean get() = signum() > 0 && magnitudeBitLength() == 1
