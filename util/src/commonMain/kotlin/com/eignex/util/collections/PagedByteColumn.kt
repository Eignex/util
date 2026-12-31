package com.eignex.util.collections

import com.eignex.util.collections.internals.grownListCapacity

/**
 * Lazily paged primitive [Byte] column of length [size] where untouched pages read as zero.
 * When [promotion] admits a fully allocated column, storage consolidates into a contiguous [ByteArray].
 */
class PagedByteColumn private constructor(
    size: Int,
    private val promotion: ContiguousColumnPromotion?,
    initialDense: ByteArray?,
) {
    /** Create a zero-initialized paged byte column of length [size]. */
    constructor(size: Int, promotion: ContiguousColumnPromotion? = null) : this(
        size,
        promotion?.takeIf { it.supports(size, Byte.SIZE_BYTES) },
        initialDense = null,
    )

    init {
        require(size >= 0) { "Column size must be non-negative: $size" }
    }

    /** Logical number of entries in this column. */
    var size: Int = size
        private set

    private var pageCount = if (initialDense != null) 0 else ((size.toLong() + PAGE_MASK) ushr PAGE_SHIFT).toInt()
    private var pages = if (initialDense != null) emptyArray() else arrayOfNulls<ByteArray>(pageCount)
    private var dense: ByteArray? = initialDense
    private var allocatedValues = if (initialDense != null) size.toLong() else 0L

    /**
     * Borrow the single contiguous backing array when already dense or backed by one allocated page,
     * or `null` otherwise. Updates through [set] remain visible in the borrowed array until [grow]
     * reallocates it.
     */
    fun borrowContiguous(): ByteArray? = dense ?: if (pageCount == 1) pages[0] else null

    /**
     * Extend the logical length to [newSize], initializing newly reachable entries to zero.
     * Values at or below [size] are ignored.
     */
    fun grow(newSize: Int) {
        if (newSize <= size) return
        val contiguous = dense
        if (contiguous != null) {
            if (newSize > contiguous.size) {
                val nextCap = if (contiguous.size == 0) {
                    newSize
                } else {
                    grownListCapacity(contiguous.size, newSize.toLong())
                }
                dense = contiguous.copyOf(nextCap)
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
                    pages[oldLastPage] = oldPage.copyOf(targetLen)
                    allocatedValues += targetLen - oldPage.size
                }
            }
        }
        val nextPageCount = ((newSize.toLong() + PAGE_MASK) ushr PAGE_SHIFT).toInt()
        if (nextPageCount > pages.size) {
            val nextCap = if (pages.size == 0) nextPageCount else grownListCapacity(pages.size, nextPageCount.toLong())
            pages = pages.copyOf(nextCap)
        }
        pageCount = nextPageCount
        size = newSize
    }

    /**
     * Return a contiguous copy of all pages when the column spans multiple pages, every page is
     * allocated, and [size] does not exceed [maxSize]; return `null` otherwise.
     */
    fun copyFullyAllocatedPages(maxSize: Int): ByteArray? {
        if (size > maxSize || pageCount <= 1 || allocatedValues != size.toLong()) return null
        val contiguous = ByteArray(size)
        for (page in 0 until pageCount) checkNotNull(pages[page]).copyInto(contiguous, page shl PAGE_SHIFT)
        return contiguous
    }

    /**
     * Return the byte at [index], or `0` when its page is unallocated.
     *
     * @throws IndexOutOfBoundsException if [index] is outside `0 until size`.
     */
    operator fun get(index: Int): Byte {
        if (index < 0 || index >= size) failIndex(index)
        val contiguous = dense
        if (contiguous != null) return contiguous[index]
        return pages[index ushr PAGE_SHIFT]?.get(index and PAGE_MASK) ?: 0
    }

    /**
     * Set the byte at [index] to [value], allocating its page on the first non-zero write.
     *
     * @throws IndexOutOfBoundsException if [index] is outside `0 until size`.
     */
    operator fun set(index: Int, value: Byte) {
        if (index < 0 || index >= size) failIndex(index)
        val contiguous = dense
        if (contiguous != null) {
            contiguous[index] = value
            return
        }
        val pageIndex = index ushr PAGE_SHIFT
        val offset = index and PAGE_MASK
        val page = pages[pageIndex]
        if (page == null) {
            if (value == 0.toByte()) return
            val installed = ByteArray(minOf(PAGE_SIZE, size - (pageIndex shl PAGE_SHIFT)))
            installed[offset] = value
            pages[pageIndex] = installed
            allocatedValues += installed.size
            if (
                allocatedValues == size.toLong() &&
                promotion?.supports(size, Byte.SIZE_BYTES) == true &&
                promotion.admit(pageCount, size)
            ) {
                dense = if (pageCount == 1) installed else checkNotNull(copyFullyAllocatedPages(size))
                pages = emptyArray()
                pageCount = 0
            }
            return
        }
        page[offset] = value
    }

    private fun failIndex(index: Int): Nothing =
        throw IndexOutOfBoundsException("Index $index out of bounds for length $size")

    /** Factory methods for constructing [PagedByteColumn] instances. */
    companion object {
        private const val PAGE_SHIFT: Int = 8
        private const val PAGE_SIZE: Int = 1 shl PAGE_SHIFT
        private const val PAGE_MASK: Int = PAGE_SIZE - 1

        /** Wrap an existing [backing] array directly as a dense [PagedByteColumn] without copying. */
        fun dense(backing: ByteArray): PagedByteColumn = PagedByteColumn(backing.size, null, backing)
    }
}
