package com.eignex.util.collections

/**
 * Policy deciding when a fully allocated [PagedIntColumn] or [PagedByteColumn] may promote its
 * pages into a single contiguous backing array up to [maxBytes], charging copy work via [chargeCopy].
 */
class ContiguousColumnPromotion(
    private val maxBytes: Int,
    private val chargeCopy: (Long) -> Boolean,
) {
    init {
        require(maxBytes >= 0) { "maxBytes must be non-negative: $maxBytes" }
    }

    /** Return whether a column of [size] values of [bytesPerValue] bytes each fits within [maxBytes]. */
    fun supports(size: Int, bytesPerValue: Int): Boolean =
        bytesPerValue > 0 && size in 1..maxBytes / bytesPerValue

    /** Return whether promoting [pageCount] pages totaling [size] entries is permitted under [chargeCopy]. */
    fun admit(pageCount: Int, size: Int): Boolean =
        pageCount == 1 || chargeCopy(size * 2L + 4L)
}
