package com.eignex.util.linalg

import kotlin.math.abs
import kotlin.math.sqrt

// Smallest positive normal IEEE-754 binary64 value (2^-1022 = Double.fromBits(1L shl 52)).
@PublishedApi
internal const val DOUBLE_MIN_NORMAL: Double = 2.2250738585072014e-308

/**
 * Allocation-free sparse-slice kernels over caller-owned workspace buffers.
 *
 * Methods suffixed `Unchecked` omit window, index, and aliasing validation so callers in tight
 * loops enforce those invariants once. An epoch workspace pairs a dense [DoubleArray] accumulator
 * with an [IntArray] mark array and a nonzero `epoch`: entries whose mark differs from `epoch`
 * are treated as zero and appended to the touched index list, so clearing costs only the number of
 * touched entries rather than the full dimension.
 */
object SparseSlices {
    /**
     * Scatter `alpha * values(valueOffset + k)` into `accumulator(indices(indexOffset + k))` for
     * `k in 0 until count`, recording newly touched indices into [touched] starting at
     * `touchedOffset + touchedCount` and returning the updated touched count.
     */
    @Suppress("LongParameterList")
    fun scatterAxpyUnchecked(
        alpha: Double,
        indices: IntArray,
        indexOffset: Int,
        values: DoubleArray,
        valueOffset: Int,
        count: Int,
        accumulator: DoubleArray,
        marks: IntArray,
        epoch: Int,
        touched: IntArray,
        touchedOffset: Int,
        touchedCount: Int,
    ): Int {
        var total = touchedCount
        for (k in 0 until count) {
            val index = indices[indexOffset + k]
            val previous = if (marks[index] == epoch) {
                accumulator[index]
            } else {
                marks[index] = epoch
                touched[touchedOffset + total] = index
                total++
                0.0
            }
            accumulator[index] = previous + alpha * values[valueOffset + k]
        }
        return total
    }

    /**
     * Scatter `alpha * values(valueOffset + k)` directly into `accumulator(indices(indexOffset + k))`
     * for `k in 0 until count` without epoch tracking.
     */
    @Suppress("LongParameterList")
    fun scatterAxpyDenseUnchecked(
        alpha: Double,
        indices: IntArray,
        indexOffset: Int,
        values: DoubleArray,
        valueOffset: Int,
        count: Int,
        accumulator: DoubleArray,
    ) {
        for (k in 0 until count) {
            accumulator[indices[indexOffset + k]] += alpha * values[valueOffset + k]
        }
    }

    /**
     * Zero the entries of [values] and [marks] listed in `touched(touchedOffset + k)` for
     * `k in 0 until touchedCount`.
     */
    fun clearTouchedUnchecked(
        touched: IntArray,
        touchedOffset: Int,
        touchedCount: Int,
        values: DoubleArray,
        marks: IntArray,
    ) {
        for (k in 0 until touchedCount) {
            val index = touched[touchedOffset + k]
            values[index] = 0.0
            marks[index] = 0
        }
    }

    /** Compute the overflow- and underflow-safe Euclidean norm of [values]. */
    fun nrm2(values: DoubleArray): Double = euclideanNorm(values.size) { values[it] }
}

/**
 * Compute the Euclidean norm of the [count] values supplied by [valueAt], rescaling by the maximum
 * magnitude whenever the direct sum of squares overflows or underflows below normal binary64 range.
 */
inline fun euclideanNorm(count: Int, valueAt: (Int) -> Double): Double {
    require(count >= 0) { "Count must be non-negative: $count" }
    var squares = 0.0
    var k = 0
    if (count >= 64) {
        // Independent sums avoid serialising every load behind one addition chain.
        var squares1 = 0.0
        var squares2 = 0.0
        var squares3 = 0.0
        while (k < count - 3) {
            val v0 = valueAt(k)
            val v1 = valueAt(k + 1)
            val v2 = valueAt(k + 2)
            val v3 = valueAt(k + 3)
            squares += v0 * v0
            squares1 += v1 * v1
            squares2 += v2 * v2
            squares3 += v3 * v3
            k += 4
        }
        squares += squares1 + squares2 + squares3
    }
    while (k < count) {
        val v = valueAt(k)
        squares += v * v
        k++
    }
    if (squares.isFinite() && squares >= DOUBLE_MIN_NORMAL) return sqrt(squares)
    var maximum = 0.0
    for (i in 0 until count) {
        val magnitude = abs(valueAt(i))
        if (magnitude > maximum) maximum = magnitude
    }
    if (maximum == 0.0 || maximum.isInfinite()) return sqrt(squares)
    var scaledSquares = 0.0
    for (i in 0 until count) {
        val scaled = valueAt(i) / maximum
        scaledSquares += scaled * scaled
    }
    return maximum * sqrt(scaledSquares)
}
