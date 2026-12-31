package com.eignex.util.collections

/**
 * Intrusive doubly-linked bucket lists partitioning members in `0 until dimension` by integer count
 * in `0..maxCount`, enabling O(1) insertion, removal, count updates, and minimum-count lookup.
 */
class CountBuckets(dimension: Int, maxCount: Int = dimension) {
    init {
        require(dimension >= 0) { "Dimension must be non-negative: $dimension" }
        require(maxCount >= 0) { "maxCount must be non-negative: $maxCount" }
    }

    private val first = IntArray(maxCount + 1) { -1 }
    private val next = IntArray(dimension) { -1 }
    private val previous = IntArray(dimension) { -1 }
    private val count = IntArray(dimension) { -1 }

    /** Return the head member currently in bucket [size], or `-1` when that bucket is empty. */
    fun first(size: Int): Int = first[size]

    /** Return the successor of [index] in its current bucket, or `-1` when it is the tail or inactive. */
    fun next(index: Int): Int = next[index]

    /** Return whether [index] is currently placed in any bucket. */
    fun isActive(index: Int): Boolean = count[index] >= 0

    /** Remove every member from all buckets. */
    fun reset() {
        first.fill(-1)
        next.fill(-1)
        previous.fill(-1)
        count.fill(-1)
    }

    /** Move [index] into bucket [size], inserting it if inactive; no-op when already in bucket [size]. */
    fun move(index: Int, size: Int) {
        if (count[index] == size) return
        remove(index)
        count[index] = size
        val head = first[size]
        next[index] = head
        if (head >= 0) previous[head] = index
        first[size] = index
    }

    /** Remove [index] from its current bucket; no-op if already inactive. */
    fun remove(index: Int) {
        val size = count[index]
        if (size < 0) return
        val before = previous[index]
        val after = next[index]
        if (before < 0) first[size] = after else next[before] = after
        if (after >= 0) previous[after] = before
        previous[index] = -1
        next[index] = -1
        count[index] = -1
    }
}
