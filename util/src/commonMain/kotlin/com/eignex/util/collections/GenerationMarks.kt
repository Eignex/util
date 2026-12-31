package com.eignex.util.collections

import com.eignex.util.collections.internals.grownListCapacity

/**
 * Reusable set of non-negative integer identifiers in `0 until capacity` that clears in O(1) time
 * by advancing a generation counter, resetting the backing stamp array only when the counter wraps.
 */
class GenerationMarks(size: Int) {
    init {
        require(size >= 0) { "Capacity must be non-negative: $size" }
    }

    private var stamps = IntArray(size)
    internal var generation = 1

    /** Grow the backing stamp array to hold at least [size] identifiers while preserving current marks. */
    fun ensureCapacity(size: Int) {
        if (stamps.size < size) {
            val nextCap = if (stamps.size == 0) size else grownListCapacity(stamps.size, size.toLong())
            stamps = stamps.copyOf(nextCap)
        }
    }

    /** Discard all marks in O(1) time, wiping the backing array only on generation counter wrap-around. */
    fun clear() {
        if (generation == Int.MAX_VALUE) {
            stamps.fill(0)
            generation = 0
        }
        generation++
    }

    /** Return whether [id] is marked in the current generation. */
    operator fun contains(id: Int): Boolean = stamps[id] == generation

    /** Mark [id] in the current generation and return `true` if it was not already marked. */
    fun add(id: Int): Boolean {
        if (id in this) return false
        stamps[id] = generation
        return true
    }

    /** Remove [id] from the current generation. */
    fun remove(id: Int) {
        stamps[id] = 0
    }
}
