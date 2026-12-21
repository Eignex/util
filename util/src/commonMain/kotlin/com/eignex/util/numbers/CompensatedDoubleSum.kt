package com.eignex.util.numbers

/**
 * Mutable compensated binary64 accumulator using Knuth's `TwoSum` error-free transformation
 * (`hi + lo`) with a non-finite overflow latch.
 *
 * Keeps incremental updates accurate in the presence of cancellation while remaining strictly within
 * IEEE-754 floating-point arithmetic.
 */
class CompensatedDoubleSum {
    /** Leading binary64 component, or [Double.NaN] when [overflowed] is true. */
    var hi: Double = 0.0
        private set

    /** Compensating binary64 error component, or `0.0` when [overflowed] is true. */
    var lo: Double = 0.0
        private set

    /** Latched true when any input or intermediate sum is non-finite. */
    var overflowed: Boolean = false
        private set

    /** Reset to zero and clear [overflowed]. */
    fun clear() {
        hi = 0.0
        lo = 0.0
        overflowed = false
    }

    /** Set this accumulator to [value], latching [overflowed] if [value] is non-finite. */
    fun set(value: Double) {
        if (!value.isFinite()) {
            latchOverflow()
            return
        }
        hi = value
        lo = 0.0
        overflowed = false
    }

    /** Copy the components and [overflowed] latch of [other] into this accumulator. */
    fun copyFrom(other: CompensatedDoubleSum) {
        hi = other.hi
        lo = other.lo
        overflowed = other.overflowed
    }

    /**
     * Add [term] using Knuth's `TwoSum` and re-normalize the pair.
     *
     * @return `true` when the updated sum remains finite, `false` when [overflowed] is latched.
     */
    fun add(term: Double): Boolean {
        if (!term.isFinite()) {
            latchOverflow()
            return false
        }
        if (overflowed) return false
        val s = hi + term
        if (!s.isFinite()) {
            latchOverflow()
            return false
        }
        val v = s - hi
        val e = (hi - (s - v)) + (term - v)
        val newLo = lo + e
        val normHi = s + newLo
        if (!normHi.isFinite()) {
            latchOverflow()
            return false
        }
        hi = normHi
        lo = newLo - (normHi - s)
        return true
    }

    /**
     * Subtract [term] using Knuth's `TwoSum` and re-normalize the pair.
     *
     * @return `true` when the updated sum remains finite, `false` when [overflowed] is latched.
     */
    fun subtract(term: Double): Boolean = add(-term)

    /** The summed binary64 value, or [Double.NaN] when [overflowed] is true. */
    fun value(): Double = if (overflowed) Double.NaN else hi + lo

    /** Compensated residual `(hi - bound) + lo`, or [Double.NaN] when [overflowed] is true. */
    fun residual(bound: Double): Double = if (overflowed) Double.NaN else (hi - bound) + lo

    /** Compensated negated residual `(bound - hi) - lo`, or [Double.NaN] when [overflowed] is true. */
    fun negatedResidual(bound: Double): Double = if (overflowed) Double.NaN else (bound - hi) - lo

    private fun latchOverflow() {
        overflowed = true
        hi = Double.NaN
        lo = 0.0
    }
}
