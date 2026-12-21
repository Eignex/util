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
    fun clear() {
        tier = TIER_LONG
        narrow = 0L
        big = BIG_ZERO
    }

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
            TIER_LONG -> {
                tier = TIER_LONG
                narrow = other.narrow
                big = BIG_ZERO
            }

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
        when (tier) {
            TIER_LONG -> {
                narrow = checkedAdd(narrow, value) {
                    val w = ensureWide()
                    w.setLong(narrow)
                    w.addLong(value)
                    tier = TIER_INT128
                    return
                }
            }

            TIER_INT128 -> {
                val w = checkNotNull(wide)
                val savedHi = w.hi
                val savedLo = w.lo
                w.addLong(value)
                finishWide(w, savedHi, savedLo) { rawInt128ToBigInt(savedHi, savedLo) + bigIntOf(value) }
            }

            else -> storeBig(big + bigIntOf(value))
        }
    }

    /** Subtract [value]. */
    fun subtract(value: Long) {
        if (value == 0L) return
        when (tier) {
            TIER_LONG -> {
                narrow = checkedSub(narrow, value) {
                    val w = ensureWide()
                    w.setLong(narrow)
                    w.subtractLong(value)
                    tier = TIER_INT128
                    return
                }
            }

            TIER_INT128 -> {
                val w = checkNotNull(wide)
                val savedHi = w.hi
                val savedLo = w.lo
                w.subtractLong(value)
                finishWide(w, savedHi, savedLo) { rawInt128ToBigInt(savedHi, savedLo) - bigIntOf(value) }
            }

            else -> storeBig(big - bigIntOf(value))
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
            TIER_INT128 -> {
                val otherWide = checkNotNull(other.wide)
                val oHi = otherWide.hi
                val oLo = otherWide.lo
                when (tier) {
                    TIER_LONG -> {
                        val w = ensureWide()
                        w.setLong(narrow)
                        w.add(otherWide)
                        finishWide(w, narrow shr 63, narrow) { bigIntOf(narrow) + rawInt128ToBigInt(oHi, oLo) }
                    }

                    TIER_INT128 -> {
                        val w = checkNotNull(wide)
                        val savedHi = w.hi
                        val savedLo = w.lo
                        w.add(otherWide)
                        finishWide(w, savedHi, savedLo) {
                            rawInt128ToBigInt(savedHi, savedLo) + rawInt128ToBigInt(oHi, oLo)
                        }
                    }

                    else -> storeBig(big + rawInt128ToBigInt(oHi, oLo))
                }
            }

            else -> storeBig(toBigInt() + other.big)
        }
    }

    /** Subtract the current value of [other]. */
    fun subtract(other: ExactIntSum) {
        if (this === other) {
            clear()
            return
        }
        when (other.tier) {
            TIER_LONG -> subtract(other.narrow)
            TIER_INT128 -> {
                val otherWide = checkNotNull(other.wide)
                val oHi = otherWide.hi
                val oLo = otherWide.lo
                when (tier) {
                    TIER_LONG -> {
                        val w = ensureWide()
                        w.setLong(narrow)
                        w.subtract(otherWide)
                        finishWide(w, narrow shr 63, narrow) { bigIntOf(narrow) - rawInt128ToBigInt(oHi, oLo) }
                    }

                    TIER_INT128 -> {
                        val w = checkNotNull(wide)
                        val savedHi = w.hi
                        val savedLo = w.lo
                        w.subtract(otherWide)
                        finishWide(w, savedHi, savedLo) {
                            rawInt128ToBigInt(savedHi, savedLo) - rawInt128ToBigInt(oHi, oLo)
                        }
                    }

                    else -> storeBig(big - rawInt128ToBigInt(oHi, oLo))
                }
            }

            else -> storeBig(toBigInt() - other.big)
        }
    }

    /** Add the exact product `a · b`. */
    fun addProduct(a: Long, b: Long) {
        if (a == 0L || b == 0L) return
        when (tier) {
            TIER_LONG -> {
                val product = checkedMul(a, b) {
                    promoteLongAndAddProduct(a, b)
                    return
                }
                narrow = checkedAdd(narrow, product) {
                    promoteLongAndAddProduct(a, b)
                    return
                }
            }

            TIER_INT128 -> {
                val w = checkNotNull(wide)
                val savedHi = w.hi
                val savedLo = w.lo
                w.addProduct(a, b)
                finishWide(w, savedHi, savedLo) {
                    rawInt128ToBigInt(savedHi, savedLo) + bigIntOf(a) * bigIntOf(b)
                }
            }

            else -> storeBig(big + bigIntOf(a) * bigIntOf(b))
        }
    }

    /** Subtract the exact product `a · b`. */
    fun subtractProduct(a: Long, b: Long) {
        if (a == 0L || b == 0L) return
        when (tier) {
            TIER_LONG -> {
                val product = checkedMul(a, b) {
                    promoteLongAndSubtractProduct(a, b)
                    return
                }
                narrow = checkedSub(narrow, product) {
                    promoteLongAndSubtractProduct(a, b)
                    return
                }
            }

            TIER_INT128 -> {
                val w = checkNotNull(wide)
                val savedHi = w.hi
                val savedLo = w.lo
                w.subtractProduct(a, b)
                finishWide(w, savedHi, savedLo) {
                    rawInt128ToBigInt(savedHi, savedLo) - bigIntOf(a) * bigIntOf(b)
                }
            }

            else -> storeBig(big - bigIntOf(a) * bigIntOf(b))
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
        when (tier) {
            TIER_LONG -> {
                val diff = checkedSub(after, before) {
                    promoteLongAndAddDelta(coefficient, before, after)
                    return
                }
                val term = checkedMul(coefficient, diff) {
                    promoteLongAndAddDelta(coefficient, before, after)
                    return
                }
                narrow = checkedAdd(narrow, term) {
                    promoteLongAndAddDelta(coefficient, before, after)
                    return
                }
            }

            TIER_INT128 -> {
                val w = checkNotNull(wide)
                val savedHi = w.hi
                val savedLo = w.lo
                applyDeltaWide(w, coefficient, before, after)
                finishWide(w, savedHi, savedLo) {
                    rawInt128ToBigInt(savedHi, savedLo) +
                        bigIntOf(coefficient) * (bigIntOf(after) - bigIntOf(before))
                }
            }

            else -> storeBig(big + bigIntOf(coefficient) * (bigIntOf(after) - bigIntOf(before)))
        }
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

    private fun promoteLongAndAddProduct(a: Long, b: Long) {
        val saved = narrow
        val w = ensureWide()
        w.setLong(saved)
        w.addProduct(a, b)
        finishWide(w, saved shr 63, saved) { bigIntOf(saved) + bigIntOf(a) * bigIntOf(b) }
    }

    private fun promoteLongAndSubtractProduct(a: Long, b: Long) {
        val saved = narrow
        val w = ensureWide()
        w.setLong(saved)
        w.subtractProduct(a, b)
        finishWide(w, saved shr 63, saved) { bigIntOf(saved) - bigIntOf(a) * bigIntOf(b) }
    }

    private fun promoteLongAndAddDelta(coefficient: Long, before: Long, after: Long) {
        val saved = narrow
        val w = ensureWide()
        w.setLong(saved)
        applyDeltaWide(w, coefficient, before, after)
        finishWide(w, saved shr 63, saved) {
            bigIntOf(saved) + bigIntOf(coefficient) * (bigIntOf(after) - bigIntOf(before))
        }
    }

    private fun applyDeltaWide(w: Int128, coefficient: Long, before: Long, after: Long) {
        val diff = checkedSub(after, before) {
            w.addProduct(coefficient, after)
            w.subtractProduct(coefficient, before)
            return
        }
        w.addProduct(coefficient, diff)
    }

    private inline fun finishWide(w: Int128, savedHi: Long, savedLo: Long, fallback: () -> BigInt) {
        if (w.overflow) {
            w.setRaw(savedHi, savedLo)
            storeBig(fallback())
        } else if (w.fitsLong()) {
            narrow = w.lo
            tier = TIER_LONG
            big = BIG_ZERO
        } else {
            tier = TIER_INT128
            big = BIG_ZERO
        }
    }

    private fun storeBig(value: BigInt) {
        if (value.fitsLong()) {
            narrow = value.toLong()
            big = BIG_ZERO
            tier = TIER_LONG
            return
        }
        if (value.magnitudeBitLength() <= 127) {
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

internal fun rawInt128ToBigInt(hi: Long, lo: Long): BigInt =
    (bigIntOf(hi) shl 64) + bigIntOf(lo.toULong())
