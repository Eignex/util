package com.eignex.util.numbers

import kotlin.math.abs

/**
 * Mutable exact signed integer accumulator backed by three width tiers: `Long`, [Int128], and [BigInt].
 *
 * Operations stay allocation-free while values remain within 64 or 128 bits, promoting to wider tiers
 * on overflow and demoting back when a subsequent update brings the sum back into a narrower range.
 */
class ExactIntSum {
    // Invariant: `tier == TIER_LONG` iff the current value fits a signed 64-bit Long.
    private var tier: Int = TIER_LONG
    private var narrow: Long = 0L
    private var wide: Int128? = null
    private var big: BigInt = BIG_ZERO

    /** Reset to zero. */
    fun clear() = set(0L)

    /** Set this accumulator to [value]. */
    fun set(value: Long) {
        tier = TIER_LONG
        narrow = value
        big = BIG_ZERO
    }

    /** Set this accumulator to [value], storing it in the narrowest tier that holds it. */
    fun set(value: BigInt) {
        storeBig(value)
    }

    /** Copy the current value of [other] into this accumulator. */
    fun copyFrom(other: ExactIntSum) {
        if (this === other) return
        when (other.tier) {
            TIER_LONG -> set(other.narrow)
            TIER_INT128 -> {
                ensureWide().copyFrom(checkNotNull(other.wide))
                tier = TIER_INT128
                big = BIG_ZERO
            }

            else -> {
                tier = TIER_BIG
                big = other.big
            }
        }
    }

    /** Whether the current value is zero. */
    fun isZero(): Boolean = tier == TIER_LONG && narrow == 0L

    /** Whether the current value fits a signed 64-bit `Long`. */
    fun fitsLong(): Boolean = tier == TIER_LONG

    /** `-1`, `0`, or `1` as the current value is negative, zero, or positive. */
    fun signum(): Int = when (tier) {
        TIER_LONG -> narrow.compareTo(0L)
        TIER_INT128 -> if (checkNotNull(wide).hi < 0L) -1 else 1
        else -> big.signum()
    }

    /** The value as a `Long`; valid only when [fitsLong] holds. */
    fun toLong(): Long {
        if (tier != TIER_LONG) throw ArithmeticException("ExactIntSum out of Long range")
        return narrow
    }

    /** The value saturated to `[Long.MIN_VALUE, Long.MAX_VALUE]`. */
    fun toLongSaturated(): Long = when (tier) {
        TIER_LONG -> narrow
        TIER_INT128 -> if (checkNotNull(wide).hi < 0L) Long.MIN_VALUE else Long.MAX_VALUE
        else -> if (big.signum() < 0) Long.MIN_VALUE else Long.MAX_VALUE
    }

    /** `|value|` saturated to [Long.MAX_VALUE]. */
    fun saturatedAbsLong(): Long = when (tier) {
        TIER_LONG -> if (narrow == Long.MIN_VALUE) Long.MAX_VALUE else abs(narrow)
        else -> Long.MAX_VALUE
    }

    /** The exact value as a [BigInt]. */
    fun toBigInt(): BigInt = when (tier) {
        TIER_LONG -> bigIntOf(narrow)
        TIER_INT128 -> checkNotNull(wide).toBigInt()
        else -> big
    }

    /** The exact value as a [BigFraction]. */
    fun toFraction(): BigFraction = when (tier) {
        TIER_LONG -> BigFraction.ofLong(narrow)
        else -> BigFraction.of(toBigInt(), BIG_ONE)
    }

    /** The [Double] nearest to the current value, ties to even. */
    fun toDouble(): Double = when (tier) {
        TIER_LONG -> narrow.toDouble()
        TIER_INT128 -> checkNotNull(wide).toDouble()
        else -> big.toDouble()
    }

    /** Compare this accumulator with [other]. */
    operator fun compareTo(other: Long): Int = when (tier) {
        TIER_LONG -> narrow.compareTo(other)
        TIER_INT128 -> if (checkNotNull(wide).hi < 0L) -1 else 1
        else -> big.signum()
    }

    /** Compare this accumulator with [other]. */
    operator fun compareTo(other: BigInt): Int {
        if (other.fitsLong()) return compareTo(other.toLong())
        return toBigInt().compareTo(other)
    }

    /** Compare this accumulator with [other]. */
    operator fun compareTo(other: ExactIntSum): Int {
        val sign = signum()
        val otherSign = other.signum()
        if (sign != otherSign || sign == 0) return sign.compareTo(otherSign)
        return when {
            tier == TIER_LONG && other.tier == TIER_LONG -> narrow.compareTo(other.narrow)
            tier == TIER_LONG -> -sign
            other.tier == TIER_LONG -> sign
            tier == TIER_INT128 && other.tier == TIER_INT128 -> {
                val a = checkNotNull(wide)
                val b = checkNotNull(other.wide)
                if (a.hi != b.hi) a.hi.compareTo(b.hi) else a.lo.toULong().compareTo(b.lo.toULong())
            }

            else -> toBigInt().compareTo(other.toBigInt())
        }
    }

    /** Add [value]. */
    fun add(value: Long) {
        if (value == 0L) return
        if (tier == TIER_LONG) {
            narrow = checkedAdd(narrow, value) {
                promoteLong().addLong(value)
                return
            }
        } else {
            updateWide({ it.addLong(value) }) { it + bigIntOf(value) }
        }
    }

    /** Subtract [value]. */
    fun subtract(value: Long) {
        if (value == 0L) return
        if (tier == TIER_LONG) {
            narrow = checkedSub(narrow, value) {
                promoteLong().subtractLong(value)
                return
            }
        } else {
            updateWide({ it.subtractLong(value) }) { it - bigIntOf(value) }
        }
    }

    /** Add [value]. */
    fun add(value: BigInt) {
        if (value.isZero()) return
        if (value.fitsLong()) {
            add(value.toLong())
            return
        }
        storeBig(toBigInt() + value)
    }

    /** Subtract [value]. */
    fun subtract(value: BigInt) {
        if (value.isZero()) return
        if (value.fitsLong()) {
            subtract(value.toLong())
            return
        }
        storeBig(toBigInt() - value)
    }

    /** Add the current value of [other]. */
    fun add(other: ExactIntSum) {
        when (other.tier) {
            TIER_LONG -> add(other.narrow)
            TIER_INT128 -> updateWide({ it.add(checkNotNull(other.wide)) }) { it + other.toBigInt() }
            else -> storeBig(toBigInt() + other.big)
        }
    }

    /** Subtract the current value of [other]. */
    fun subtract(other: ExactIntSum) {
        if (this === other) return clear()
        when (other.tier) {
            TIER_LONG -> subtract(other.narrow)
            TIER_INT128 -> updateWide({ it.subtract(checkNotNull(other.wide)) }) { it - other.toBigInt() }
            else -> storeBig(toBigInt() - other.big)
        }
    }

    /** Add the exact product `a · b`. */
    fun addProduct(a: Long, b: Long) {
        if (a == 0L || b == 0L) return
        if (tier == TIER_LONG) {
            val product = checkedMul(a, b) { return addWideProduct(a, b) }
            add(product)
        } else {
            addWideProduct(a, b)
        }
    }

    /** Subtract the exact product `a · b`. */
    fun subtractProduct(a: Long, b: Long) {
        if (a == 0L || b == 0L) return
        if (tier == TIER_LONG) {
            val product = checkedMul(a, b) { return subtractWideProduct(a, b) }
            subtract(product)
        } else {
            subtractWideProduct(a, b)
        }
    }

    /** Add the exact product `a · b`. */
    fun addProduct(a: BigInt, b: Long) {
        if (b == 0L || a.isZero()) return
        if (a.fitsLong()) {
            addProduct(a.toLong(), b)
            return
        }
        storeBig(toBigInt() + a * bigIntOf(b))
    }

    /** Add `coefficient · (after − before)` exactly. */
    fun addDelta(coefficient: Long, before: Long, after: Long) {
        if (coefficient == 0L || before == after) return
        val diff = checkedSub(after, before) {
            updateWide({
                it.addProduct(coefficient, after)
                it.subtractProduct(coefficient, before)
            }) { it + bigIntOf(coefficient) * (bigIntOf(after) - bigIntOf(before)) }
            return
        }
        addProduct(coefficient, diff)
    }

    /** Add `coefficient · (after − before)` exactly. */
    fun addDelta(coefficient: BigInt, before: Long, after: Long) {
        if (before == after || coefficient.isZero()) return
        if (coefficient.fitsLong()) {
            addDelta(coefficient.toLong(), before, after)
            return
        }
        storeBig(toBigInt() + coefficient * (bigIntOf(after) - bigIntOf(before)))
    }

    private fun addWideProduct(a: Long, b: Long) {
        updateWide({ it.addProduct(a, b) }) { it + bigIntOf(a) * bigIntOf(b) }
    }

    private fun subtractWideProduct(a: Long, b: Long) {
        updateWide({ it.subtractProduct(a, b) }) { it - bigIntOf(a) * bigIntOf(b) }
    }

    private fun promoteLong(): Int128 {
        val w = ensureWide()
        w.setLong(narrow)
        tier = TIER_INT128
        return w
    }

    private inline fun updateWide(update: (Int128) -> Unit, fallback: (BigInt) -> BigInt) {
        if (tier == TIER_BIG) return storeBig(fallback(big))
        val w = if (tier == TIER_LONG) promoteLong() else checkNotNull(wide)
        val savedHi = w.hi
        val savedLo = w.lo
        update(w)
        if (w.overflow) {
            // Restore before reading either operand again: the caller may be adding this sum to itself.
            w.setRaw(savedHi, savedLo)
            storeBig(fallback(w.toBigInt()))
        } else if (w.fitsLong()) {
            set(w.lo)
        }
    }

    private fun storeBig(value: BigInt) {
        if (value.fitsLong()) return set(value.toLong())
        if (value.fitsInt128()) {
            val mag = value.abs()
            val uLo = mag.toLong().toULong()
            val uHi = (mag shr 64).toLong().toULong()
            val w = ensureWide()
            if (value.signum() < 0) {
                val negLo = 0uL - uLo
                val borrow = if (uLo != 0uL) 1uL else 0uL
                val negHi = uHi.inv() + (1uL - borrow)
                w.setRaw(negHi.toLong(), negLo.toLong())
            } else {
                w.setRaw(uHi.toLong(), uLo.toLong())
            }
            big = BIG_ZERO
            tier = TIER_INT128
            return
        }
        big = value
        tier = TIER_BIG
    }

    private fun ensureWide(): Int128 = wide ?: Int128().also { wide = it }

    private companion object {
        const val TIER_LONG: Int = 0
        const val TIER_INT128: Int = 1
        const val TIER_BIG: Int = 2
    }
}

// Only the negative endpoint has a 128-bit magnitude within the signed range.
internal fun BigInt.fitsInt128(): Boolean {
    val bits = magnitudeBitLength()
    return bits <= 127 || (bits == 128 && signum() < 0 && this == -(BIG_ONE shl 127))
}

internal fun rawInt128ToBigInt(hi: Long, lo: Long): BigInt =
    (bigIntOf(hi) shl 64) + bigIntOf(lo.toULong())
