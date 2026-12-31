package com.eignex.util.arrays

/**
 * Stable bottom-up merge sort over [ids] using an equally sized distinct [scratch] buffer,
 * returning whichever of the two arrays holds the final sorted order. An entry from the earlier
 * run precedes an entry from the later run whenever [leftFirst] holds; [placed] runs after each
 * element written so cooperative callers can poll or yield.
 */
inline fun stableMergeSort(
    ids: IntArray,
    scratch: IntArray,
    leftFirst: (left: Int, right: Int) -> Boolean,
    placed: () -> Unit = {},
): IntArray {
    require(scratch.size == ids.size) { "Scratch size (${scratch.size}) must equal ids size (${ids.size})" }
    require(ids.isEmpty() || ids !== scratch) { "Scratch buffer must be distinct from ids" }
    var source = ids
    var target = scratch
    var width = 1
    while (width < source.size) {
        var from = 0
        while (from < source.size) {
            val mid = minOf(from.toLong() + width, source.size.toLong()).toInt()
            val end = minOf(mid.toLong() + width, source.size.toLong()).toInt()
            var left = from
            var right = mid
            for (out in from until end) {
                val takeLeft = right == end || (left < mid && leftFirst(source[left], source[right]))
                target[out] = if (takeLeft) source[left++] else source[right++]
                placed()
            }
            from = end
        }
        val sorted = target
        target = source
        source = sorted
        width = minOf(width.toLong() * 2, source.size.toLong()).toInt()
    }
    return source
}
