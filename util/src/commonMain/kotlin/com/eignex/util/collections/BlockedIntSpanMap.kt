package com.eignex.util.collections

import com.eignex.util.arrays.emptyLongArray

/**
 * Compact O(1) map from non-negative integer keys to non-negative integer values, returning `-1` for
 * unmapped keys. Optimized for contiguous spans mapped to one value: each 32-key block packs up to
 * two contiguous value segments into one `Long` (`0L` = empty) without sentinel fills or leading-gap
 * storage, and spills denser blocks or values at or above `2^29 - 1` to exact 32-slot pages.
 */
class BlockedIntSpanMap {
    private var blockBase = 0
    private var blocks = emptyLongArray()
    private var overflowPages: ArrayList<IntArray>? = null

    /** True once any key previously mapped to a different non-negative value has been overwritten. */
    var hasOverwrites: Boolean = false
        private set

    /** Return the non-negative value mapped to [key], or `-1` when [key] is negative or unmapped. */
    operator fun get(key: Int): Int {
        if (key < 0) return -1
        val current = blocks
        val relBlock = (key ushr BLOCK_SHIFT) - blockBase
        if (relBlock !in current.indices) return -1
        val packed = current[relBlock]
        if (packed < 0L) return overflowValue(packed, key)
        val split = (packed ushr SPLIT_SHIFT).toInt()
        val mask = ((key and BLOCK_MASK) - split) shr SIGN_SHIFT
        val a = (packed ushr ENTRY_A_SHIFT).toInt()
        val b = packed.toInt()
        return ((((a xor b) and mask) xor b) and ENTRY_MASK) - 1
    }

    /** Ensure the block table covers the inclusive key range `[minKey, maxKey]` before bulk writes. */
    fun reserveRange(minKey: Int, maxKey: Int) {
        require(minKey >= 0) { "minKey must be non-negative: $minKey" }
        require(maxKey >= minKey) { "maxKey ($maxKey) must be at least minKey ($minKey)" }
        ensureBlocks(minKey ushr BLOCK_SHIFT, maxKey ushr BLOCK_SHIFT)
    }

    /** Map single non-negative [key] to non-negative [value]. */
    fun put(key: Int, value: Int) {
        require(key >= 0) { "Key must be non-negative: $key" }
        require(value >= 0) { "Value must be non-negative: $value" }
        val block = key ushr BLOCK_SHIFT
        ensureBlocks(block, block)
        val offset = key and BLOCK_MASK
        writeBlockSpan(block - blockBase, offset, offset + 1, value)
    }

    /** Map every key in `[start, start + length)` to non-negative [value]. */
    fun putRange(start: Int, length: Int, value: Int) {
        require(start >= 0) { "Range start must be non-negative: $start" }
        require(length >= 0) { "Range length must be non-negative: $length" }
        require(value >= 0) { "Value must be non-negative: $value" }
        if (length == 0) return
        require(length - 1 <= Int.MAX_VALUE - start) { "Range overflows Int: start=$start, length=$length" }
        val lastKey = start + length - 1
        ensureBlocks(start ushr BLOCK_SHIFT, lastKey ushr BLOCK_SHIFT)
        var cur = start
        while (true) {
            val block = cur ushr BLOCK_SHIFT
            val lo = cur and BLOCK_MASK
            val blockLast = (block shl BLOCK_SHIFT) or BLOCK_MASK
            val hi = if (lastKey <= blockLast) (lastKey and BLOCK_MASK) + 1 else BLOCK_SIZE
            writeBlockSpan(block - blockBase, lo, hi, value)
            if (lastKey <= blockLast) break
            cur = blockLast + 1
        }
    }

    private fun overflowValue(packed: Long, key: Int): Int =
        checkNotNull(overflowPages)[packed.toInt()][key and BLOCK_MASK]

    private fun ensureBlocks(minBlock: Int, maxBlock: Int) {
        val current = blocks
        if (current.isEmpty()) {
            blockBase = minBlock
            blocks = LongArray(maxBlock - minBlock + 1)
            return
        }
        val oldBase = blockBase
        val oldSize = current.size
        if (minBlock >= oldBase && maxBlock < oldBase + oldSize) return
        val newBase = minOf(oldBase, minBlock)
        val newEnd = maxOf(oldBase + oldSize, maxBlock + 1)
        val needed = newEnd - newBase
        val doubled = if (oldSize > MAX_BLOCK_COUNT / 2) MAX_BLOCK_COUNT else oldSize * 2
        val newSize = minOf(MAX_BLOCK_COUNT, maxOf(needed, doubled))
        if (newBase == oldBase) {
            blocks = current.copyOf(newSize)
        } else {
            val grown = LongArray(newSize)
            current.copyInto(grown, destinationOffset = oldBase - newBase)
            blocks = grown
            blockBase = newBase
        }
    }

    private fun writeBlockSpan(relBlock: Int, lo: Int, hi: Int, value: Int) {
        val packed = blocks[relBlock]
        if (packed < 0L) {
            val page = checkNotNull(overflowPages)[packed.toInt()]
            if (!hasOverwrites && pageHasOtherValue(page, lo, hi, value)) hasOverwrites = true
            page.fill(value, lo, hi)
            return
        }
        if (value >= ENTRY_MASK) {
            if (!hasOverwrites && packed != 0L && packedHasAnyValue(packed, lo, hi)) hasOverwrites = true
            spillBlock(relBlock, packed, lo, hi, value)
            return
        }
        val encoded = value + 1
        if (!hasOverwrites && packed != 0L && packedHasOtherValue(packed, lo, hi, encoded)) {
            hasOverwrites = true
        }
        if (lo == 0 && hi == BLOCK_SIZE) {
            blocks[relBlock] = encoded.toLong()
            return
        }
        val updated = mergeBlock(packed, lo, hi, encoded)
        if (updated >= 0L) {
            blocks[relBlock] = updated
        } else {
            spillBlock(relBlock, packed, lo, hi, value)
        }
    }

    private fun pageHasOtherValue(page: IntArray, lo: Int, hi: Int, value: Int): Boolean {
        for (i in lo until hi) {
            val existing = page[i]
            if (existing >= 0 && existing != value) return true
        }
        return false
    }

    private fun packedHasAnyValue(packed: Long, lo: Int, hi: Int): Boolean {
        val split = (packed ushr SPLIT_SHIFT).toInt()
        val a = (packed ushr ENTRY_A_SHIFT).toInt() and ENTRY_MASK
        val b = packed.toInt() and ENTRY_MASK
        return (lo < split && a != 0) || (hi > split && b != 0)
    }

    private fun packedHasOtherValue(packed: Long, lo: Int, hi: Int, encoded: Int): Boolean {
        val split = (packed ushr SPLIT_SHIFT).toInt()
        val a = (packed ushr ENTRY_A_SHIFT).toInt() and ENTRY_MASK
        val b = packed.toInt() and ENTRY_MASK
        return (lo < split && a != 0 && a != encoded) || (hi > split && b != 0 && b != encoded)
    }

    private fun mergeBlock(packed: Long, lo: Int, hi: Int, encoded: Int): Long {
        val split = (packed ushr SPLIT_SHIFT).toInt()
        val b = packed.toInt() and ENTRY_MASK
        if (split == 0) {
            return when {
                encoded == b -> packed
                lo == 0 -> packBlock(hi, encoded, b)
                hi == BLOCK_SIZE -> packBlock(lo, b, encoded)
                else -> -1L
            }
        }
        val a = (packed ushr ENTRY_A_SHIFT).toInt() and ENTRY_MASK
        return when {
            lo == 0 && hi >= split -> if (encoded == b) b.toLong() else packBlock(hi, encoded, b)
            hi == BLOCK_SIZE && lo <= split -> if (encoded == a) a.toLong() else packBlock(lo, a, encoded)
            hi <= split && encoded == a -> packed
            lo >= split && encoded == b -> packed
            else -> -1L
        }
    }

    private fun spillBlock(relBlock: Int, packed: Long, lo: Int, hi: Int, value: Int) {
        val split = (packed ushr SPLIT_SHIFT).toInt()
        val a = ((packed ushr ENTRY_A_SHIFT).toInt() and ENTRY_MASK) - 1
        val b = (packed.toInt() and ENTRY_MASK) - 1
        val page = IntArray(BLOCK_SIZE)
        if (split > 0) page.fill(a, 0, split)
        page.fill(b, split, BLOCK_SIZE)
        page.fill(value, lo, hi)
        val pages = overflowPages ?: ArrayList<IntArray>().also { overflowPages = it }
        val pageIndex = pages.size
        pages.add(page)
        blocks[relBlock] = OVERFLOW_FLAG or pageIndex.toLong()
    }

    private companion object {
        // Structural layout of one 64-bit block entry covering 32 keys:
        // bit 63: overflow flag, bits 58..62: 5-bit split, bits 29..57: left value, bits 0..28: right value.
        const val BLOCK_SHIFT = 5
        const val BLOCK_SIZE = 1 shl BLOCK_SHIFT
        const val BLOCK_MASK = BLOCK_SIZE - 1
        const val ENTRY_BITS = 29
        const val ENTRY_MASK = (1 shl ENTRY_BITS) - 1
        const val ENTRY_A_SHIFT = ENTRY_BITS
        const val SPLIT_SHIFT = ENTRY_BITS * 2
        const val OVERFLOW_FLAG = Long.MIN_VALUE
        const val SIGN_SHIFT = Int.SIZE_BITS - 1
        const val MAX_BLOCK_COUNT = (Int.MAX_VALUE ushr BLOCK_SHIFT) + 1

        fun packBlock(split: Int, a: Int, b: Int): Long =
            (split.toLong() shl SPLIT_SHIFT) or
                (a.toLong() shl ENTRY_A_SHIFT) or
                b.toLong()
    }
}
