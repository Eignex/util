package com.eignex.util.collections

import com.eignex.util.arrays.emptyIntArray
import com.eignex.util.collections.internals.grownListCapacity

/**
 * Lazily paged primitive [Int] column of length [size] where untouched pages read as [default].
 * Pages whose entries all return to [default] are released. When [promotion] admits a fully
 * allocated column, storage consolidates into a contiguous [IntArray].
 */
class PagedIntColumn(
    size: Int,
    private val default: Int = 0,
    promotion: ContiguousColumnPromotion? = null,
) {
    init {
        require(size >= 0) { "Column size must be non-negative: $size" }
    }

    /** Logical number of entries in this column. */
    var size: Int = size
        private set

    private val promotion = promotion?.takeIf { it.supports(size, Int.SIZE_BYTES) }
    private var pageCount = ((size.toLong() + PAGE_MASK) ushr PAGE_SHIFT).toInt()
    private var pages = arrayOfNulls<IntArray>(pageCount)
    private var live = IntArray(pageCount)
    private var dense: IntArray? = null
    private var pageValues = 0L

    /** True once storage has been promoted or materialized into a single contiguous [IntArray]. */
    val isDense: Boolean get() = dense != null

    /** True when the column spans exactly two pages and both pages are allocated. */
    val hasTwoAllocatedPages: Boolean get() = pageCount == 2 && pageValues == size.toLong()

    /**
     * Extend the logical length to [newSize], initializing newly reachable entries to [default].
     * Values at or below [size] are ignored.
     */
    fun grow(newSize: Int) {
        if (newSize <= size) return
        val array = dense
        if (array != null) {
            if (newSize > array.size) {
                val nextCap = if (array.size == 0) newSize else grownListCapacity(array.size, newSize.toLong())
                val grown = IntArray(nextCap) { default }
                array.copyInto(grown, endIndex = size)
                dense = grown
            }
            size = newSize
            return
        }
        if (size > 0) {
            val oldLastPage = (size - 1) ushr PAGE_SHIFT
            val oldPage = pages[oldLastPage]
            if (oldPage != null) {
                val targetLen = minOf(PAGE_SIZE, newSize - (oldLastPage shl PAGE_SHIFT))
                if (targetLen > oldPage.size) {
                    val expanded = IntArray(targetLen) { default }
                    oldPage.copyInto(expanded)
                    pages[oldLastPage] = expanded
                    pageValues += targetLen - oldPage.size
                }
            }
        }
        val nextPageCount = ((newSize.toLong() + PAGE_MASK) ushr PAGE_SHIFT).toInt()
        if (nextPageCount > pages.size) {
            val nextCap = if (pages.size == 0) nextPageCount else grownListCapacity(pages.size, nextPageCount.toLong())
            pages = pages.copyOf(nextCap)
            live = live.copyOf(nextCap)
        }
        pageCount = nextPageCount
        size = newSize
    }

    /**
     * Return the value at [index], or [default] when its page is unallocated.
     *
     * @throws IndexOutOfBoundsException if [index] is outside `0 until size`.
     */
    operator fun get(index: Int): Int {
        if (index < 0 || index >= size) failIndex(index)
        return dense?.get(index) ?: pages[index ushr PAGE_SHIFT]?.get(index and PAGE_MASK) ?: default
    }

    /**
     * Set the entry at [index] to [value], allocating or releasing its page as needed.
     *
     * @throws IndexOutOfBoundsException if [index] is outside `0 until size`.
     */
    operator fun set(index: Int, value: Int) {
        if (index < 0 || index >= size) failIndex(index)
        val array = dense
        if (array != null) {
            array[index] = value
            return
        }
        val pageIndex = index ushr PAGE_SHIFT
        val offset = index and PAGE_MASK
        val page = pages[pageIndex]
        if (page == null) {
            if (value == default) return
            val installed = IntArray(minOf(PAGE_SIZE, size - (pageIndex shl PAGE_SHIFT))) { default }
            installed[offset] = value
            pages[pageIndex] = installed
            live[pageIndex] = 1
            pageValues += installed.size
            if (
                pageValues == size.toLong() &&
                promotion?.supports(size, Int.SIZE_BYTES) == true &&
                promotion.admit(pageCount, size)
            ) {
                if (pageCount == 1) installDense(installed) else materialize()
            }
            return
        }
        val old = page[offset]
        page[offset] = value
        if (old == default && value != default) live[pageIndex]++
        if (old != default && value == default && --live[pageIndex] == 0) {
            pages[pageIndex] = null
            pageValues -= page.size
        }
    }

    /**
     * Consolidate all pages into a contiguous [IntArray] and return it.
     * Indices in `0 until size` hold live entries; any trailing capacity from [grow] holds [default].
     */
    fun materialize(): IntArray {
        dense?.let { return it }
        val array = IntArray(size) { default }
        for (index in 0 until pageCount) pages[index]?.copyInto(array, index shl PAGE_SHIFT)
        installDense(array)
        return array
    }

    private fun installDense(array: IntArray) {
        dense = array
        pages = emptyArray()
        live = emptyIntArray()
        pageCount = 0
        pageValues = 0L
    }

    /**
     * Visit every allocated backing page, invoking [visit] once per page slot scanned and [action]
     * with the page's base index and backing array. When [isDense] is true, [action] is invoked once
     * with base `0` and the dense array, where only indices in `0 until size` are live entries.
     */
    fun forEachStoredPage(visit: () -> Unit, action: (Int, IntArray) -> Unit) {
        val array = dense
        if (array != null) {
            action(0, array)
            return
        }
        for (index in 0 until pageCount) {
            visit()
            pages[index]?.let { action(index shl PAGE_SHIFT, it) }
        }
    }

    private val storedValues: Long get() = if (dense != null) size.toLong() else pageValues

    /** Estimated work units required to scan every allocated entry and page slot. */
    val scanWork: Long get() = storedValues + pageCount

    /**
     * Return whether [index] is the final entry of its page or of the column.
     *
     * @throws IndexOutOfBoundsException if [index] is outside `0 until size`.
     */
    fun endsPage(index: Int): Boolean {
        if (index < 0 || index >= size) failIndex(index)
        return index == size - 1 || (dense == null && index and PAGE_MASK == PAGE_MASK)
    }

    /**
     * Byte capacity of the page containing [index].
     *
     * @throws IndexOutOfBoundsException if [index] is outside `0 until size`.
     */
    fun pageCapacityBytes(index: Int): Long {
        if (index < 0 || index >= size) failIndex(index)
        return minOf(PAGE_SIZE, size - (index and PAGE_MASK.inv())).toLong() * Int.SIZE_BYTES
    }

    /**
     * Byte capacity of the page containing [index] if it is not yet allocated, or `0L` if already
     * backed in paged or dense storage.
     *
     * @throws IndexOutOfBoundsException if [index] is outside `0 until size`.
     */
    fun unallocatedPageBytes(index: Int): Long {
        if (index < 0 || index >= size) failIndex(index)
        return if (dense != null || pages[index ushr PAGE_SHIFT] != null) 0L else pageCapacityBytes(index)
    }

    private fun failIndex(index: Int): Nothing =
        throw IndexOutOfBoundsException("Index $index out of bounds for length $size")

    private companion object {
        const val PAGE_SHIFT = 8
        const val PAGE_SIZE = 1 shl PAGE_SHIFT
        const val PAGE_MASK = PAGE_SIZE - 1
    }
}
