package com.eignex.util.collections

import com.eignex.util.arrays.argsortBy

/**
 * Disjoint, non-adjacent inclusive integer intervals `[lo(i), hi(i)]` in strictly ascending order.
 */
class IntervalUnion(
    /** Inclusive lower endpoints of each merged interval in ascending order. */
    val lo: LongArrayList,
    /** Inclusive upper endpoints of each merged interval in ascending order. */
    val hi: LongArrayList,
) {
    init {
        require(lo.size == hi.size) { "Interval endpoint lists must have equal size: ${lo.size} vs ${hi.size}" }
    }

    /** Number of disjoint merged intervals. */
    val size: Int get() = lo.size

    /** Return whether a single interval in this union covers the entire inclusive range `[from, to]`. */
    fun covers(from: Long, to: Long): Boolean {
        require(from <= to) { "Invalid interval: from=$from > to=$to" }
        var left = 0
        var right = lo.size - 1
        while (left <= right) {
            val mid = (left + right) ushr 1
            when {
                from < lo[mid] -> right = mid - 1
                from > hi[mid] -> left = mid + 1
                else -> return to <= hi[mid]
            }
        }
        return false
    }
}

/**
 * Sort and coalesce raw inclusive intervals `[rawLo(i), rawHi(i)]` into a canonical [IntervalUnion],
 * merging overlapping and adjacent (`nextLo <= prevHi + 1`) intervals. Invokes [visit] between
 * consecutive sorted intervals.
 */
inline fun mergeIntervals(rawLo: LongArrayList, rawHi: LongArrayList, visit: () -> Unit = {}): IntervalUnion {
    require(rawLo.size == rawHi.size) {
        "Interval endpoint lists must have equal size: ${rawLo.size} vs ${rawHi.size}"
    }
    val count = rawLo.size
    val lo = LongArrayList(count)
    val hi = LongArrayList(count)
    val order = argsortBy(count) { a, b ->
        val cmp = rawLo[a].compareTo(rawLo[b])
        if (cmp != 0) cmp else rawHi[a].compareTo(rawHi[b])
    }
    for (k in 0 until count) {
        if (k > 0) visit()
        val nextLo = rawLo[order[k]]
        val nextHi = rawHi[order[k]]
        require(nextLo <= nextHi) { "Invalid interval: lo=$nextLo > hi=$nextHi" }
        val last = hi.size - 1
        if (last < 0 || (hi[last] != Long.MAX_VALUE && nextLo > hi[last] + 1L)) {
            lo.add(nextLo)
            hi.add(nextHi)
        } else if (nextHi > hi[last]) {
            hi[last] = nextHi
        }
    }
    return IntervalUnion(lo, hi)
}
