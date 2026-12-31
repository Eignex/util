package com.eignex.util.arrays

/**
 * Return the first index in `[from, to)` where [before] returns `false`, or [to] when [before]
 * holds across the entire range. Requires [from] `<=` [to] and that [before] holds on a prefix of
 * `[from, to)`.
 */
inline fun partitionPoint(from: Int, to: Int, before: (Int) -> Boolean): Int {
    require(from <= to) { "Invalid range: from=$from > to=$to" }
    var low = from
    var high = to
    while (low < high) {
        val middle = ((low.toLong() + high.toLong()) shr 1).toInt()
        if (before(middle)) low = middle + 1 else high = middle
    }
    return low
}
