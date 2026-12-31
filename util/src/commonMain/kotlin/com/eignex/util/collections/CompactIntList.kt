package com.eignex.util.collections

import com.eignex.util.arrays.binarySearchInt

/**
 * Immutable random-access list of integers that keeps contiguous non-negative runs implicit without
 * allocating a backing array, and stores other selections in a primitive [IntArray].
 */
class CompactIntList @PublishedApi internal constructor(
    override val size: Int,
    /** First element of a contiguous run when [isContiguous] is true, or `0` otherwise. */
    val rangeStart: Int,
    @PublishedApi internal val backingValuesInternal: IntArray? = null,
    private val sorted: Boolean = true,
) : AbstractList<Int>(), RandomAccess {
    override fun get(index: Int): Int = valueAt(index)

    /** True when the list represents the contiguous range `[rangeStart, rangeEndExclusive)` without a backing array. */
    val isContiguous: Boolean get() = backingValuesInternal == null

    /** Exclusive upper bound of the contiguous range when [isContiguous] is true. */
    val rangeEndExclusive: Int get() = rangeStart + size

    /**
     * Return the primitive element at [index] without boxing.
     *
     * @throws IndexOutOfBoundsException if [index] is outside `0 until size`.
     */
    fun valueAt(index: Int): Int {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException("Index $index outside size $size")
        return backingValuesInternal?.get(index) ?: rangeStart + index
    }

    /** Visit each element in index order without boxing. */
    inline fun forEachValue(visit: (Int) -> Unit) {
        val backing = backingValuesInternal
        if (backing != null) {
            for (index in backing.indices) visit(backing[index])
        } else {
            val start = rangeStart
            for (offset in 0 until size) visit(start + offset)
        }
    }

    /** Return whether every element falls within `0 until count`. */
    fun allInRange(count: Int): Boolean {
        val backing = backingValuesInternal
        return when {
            size == 0 -> true
            backing == null -> rangeStart >= 0 && count >= rangeStart && size <= count - rangeStart
            else -> allValuesInRange(backing, count)
        }
    }

    /** Return whether [value] occurs in this list, using O(1) bounds for runs and binary search when sorted. */
    fun containsValue(value: Int): Boolean {
        if (size == 0) return false
        val backing = backingValuesInternal
        return when {
            backing == null -> value >= rangeStart && value - rangeStart < size
            sorted -> backing.binarySearchInt(value) >= 0
            else -> linearContains(backing, value)
        }
    }

    override fun contains(element: Int): Boolean = containsValue(element)

    /** Factory methods for constructing [CompactIntList] instances. */
    companion object {
        /** Shared empty [CompactIntList]. */
        val EMPTY: CompactIntList = CompactIntList(0, 0)

        /** Return the contiguous run `0 until size`. */
        fun range(size: Int): CompactIntList = range(0, size)

        /** Return the contiguous non-negative run `start until start + size`. */
        fun range(start: Int, size: Int): CompactIntList {
            require(start >= 0) { "Range start must be non-negative: $start" }
            require(size >= 0) { "Range size must be non-negative: $size" }
            require(size <= Int.MAX_VALUE - start) { "Range overflows Int: start=$start, size=$size" }
            return if (size == 0) EMPTY else CompactIntList(size, start)
        }

        /**
         * Capture [indices] as a [CompactIntList], reusing an existing [CompactIntList] directly and
         * collapsing contiguous non-negative runs into an implicit range.
         */
        fun snapshot(indices: List<Int>): CompactIntList = when {
            indices is CompactIntList -> indices
            indices.isEmpty() -> EMPTY
            else -> snapshotOwned(indices.toIntArray())
        }

        /**
         * Capture a copy of [indices] as a [CompactIntList], collapsing contiguous non-negative runs
         * into an implicit range.
         */
        fun snapshot(indices: IntArray): CompactIntList =
            if (indices.isEmpty()) EMPTY else snapshotOwned(indices.copyOf())

        private fun snapshotOwned(array: IntArray): CompactIntList {
            val start = array[0]
            var contiguous = start >= 0 && array.size <= Int.MAX_VALUE - start
            var isSorted = true
            for (index in 1 until array.size) {
                val prev = array[index - 1]
                val curr = array[index]
                if (curr < prev) isSorted = false
                if (contiguous && curr != prev + 1) contiguous = false
            }
            return if (contiguous) {
                CompactIntList(array.size, start)
            } else {
                CompactIntList(array.size, 0, array, isSorted)
            }
        }

        private fun allValuesInRange(values: IntArray, count: Int): Boolean {
            for (index in values.indices) {
                val value = values[index]
                if (value < 0 || value >= count) return false
            }
            return true
        }

        private fun linearContains(values: IntArray, target: Int): Boolean {
            for (index in values.indices) {
                if (values[index] == target) return true
            }
            return false
        }

        /**
         * Select every index in `0 until size` satisfying [keep], collapsing contiguous selections
         * into an implicit range. [keep] must be deterministic because non-contiguous selections
         * scan the kept window a second time to fill the backing array.
         */
        inline fun select(size: Int, keep: (Int) -> Boolean): CompactIntList {
            require(size >= 0) { "Selection size must be non-negative: $size" }
            var first = 0
            var last = -1
            var count = 0
            for (index in 0 until size) {
                if (!keep(index)) continue
                if (count == 0) first = index
                last = index
                count++
            }
            return when {
                count == 0 -> EMPTY
                count == last - first + 1 -> CompactIntList(count, first)
                else -> {
                    val selected = IntArray(count)
                    var position = 0
                    for (index in first..last) {
                        if (keep(index)) selected[position++] = index
                    }
                    CompactIntList(count, 0, selected, sorted = true)
                }
            }
        }
    }
}
