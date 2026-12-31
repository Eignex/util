package com.eignex.util.collections.storage

import com.eignex.util.collections.internals.clearPackedBit
import com.eignex.util.collections.internals.countSetBits
import com.eignex.util.collections.internals.fillBitRange
import com.eignex.util.collections.internals.getPackedBit
import com.eignex.util.collections.internals.setPackedBit

/**
 * Operations on caller-owned packed words, with no separate logical size or padding mask.
 * Bit indices must fit the supplied storage; mutating calls modify it in place.
 */
object PackedBits {
    /** Return whether [bit] is set in [bits]. */
    fun has(bits: LongArray, bit: Int): Boolean = getPackedBit(bits, bit)

    /** Set [bit] in [bits]. */
    fun set(bits: LongArray, bit: Int) = setPackedBit(bits, bit)

    /** Clear [bit] in [bits]. */
    fun clear(bits: LongArray, bit: Int) = clearPackedBit(bits, bit)

    /** Set bits `[from, to)`. */
    fun fillRange(bits: LongArray, from: Int, to: Int) {
        if (from >= to) return
        fillBitRange(bits, from, to, true)
    }

    /** Set bits `[from, to)`, invoking [onWord] before filling each full interior word. */
    inline fun fillRange(bits: LongArray, from: Int, to: Int, onWord: () -> Unit) {
        if (from >= to) return
        require(from >= 0) { "Bit range start must be non-negative" }
        val firstWord = from ushr 6
        val lastBit = to - 1
        val lastWord = lastBit ushr 6
        val firstMask = -1L shl (from and 63)
        val lastMask = -1L ushr (63 - (lastBit and 63))
        if (firstWord == lastWord) {
            bits[firstWord] = bits[firstWord] or (firstMask and lastMask)
        } else {
            bits[firstWord] = bits[firstWord] or firstMask
            for (word in firstWord + 1 until lastWord) {
                onWord()
                bits[word] = -1L
            }
            bits[lastWord] = bits[lastWord] or lastMask
        }
    }

    /**
     * Set bits `[from, to)` and return how many bits transitioned from 0 to 1,
     * invoking [onWord] before visiting each full interior word.
     */
    inline fun fillRangeCount(bits: LongArray, from: Int, to: Int, onWord: () -> Unit = {}): Int {
        if (from >= to) return 0
        require(from >= 0) { "Bit range start must be non-negative" }
        val firstWord = from ushr 6
        val lastBit = to - 1
        val lastWord = lastBit ushr 6
        val firstMask = -1L shl (from and 63)
        val lastMask = -1L ushr (63 - (lastBit and 63))
        if (firstWord == lastWord) {
            val mask = firstMask and lastMask
            val prev = bits[firstWord]
            val added = mask and prev.inv()
            if (added == 0L) return 0
            bits[firstWord] = prev or mask
            return added.countOneBits()
        }
        var count = 0
        val prevFirst = bits[firstWord]
        val addedFirst = firstMask and prevFirst.inv()
        if (addedFirst != 0L) {
            bits[firstWord] = prevFirst or firstMask
            count += addedFirst.countOneBits()
        }
        for (word in firstWord + 1 until lastWord) {
            onWord()
            val prev = bits[word]
            if (prev != -1L) {
                bits[word] = -1L
                count += prev.inv().countOneBits()
            }
        }
        val prevLast = bits[lastWord]
        val addedLast = lastMask and prevLast.inv()
        if (addedLast != 0L) {
            bits[lastWord] = prevLast or lastMask
            count += addedLast.countOneBits()
        }
        return count
    }

    /** Clear all bits with index `< exclusiveBit`. */
    fun clearBelow(bits: LongArray, exclusiveBit: Int) {
        if (exclusiveBit <= 0) return
        val fullWords = exclusiveBit ushr 6
        val rem = exclusiveBit and 63
        val limit = minOf(fullWords, bits.size)
        for (w in 0 until limit) bits[w] = 0L
        if (fullWords < bits.size && rem > 0) {
            bits[fullWords] = bits[fullWords] and ((1L shl rem) - 1L).inv()
        }
    }

    /** Clear all bits with index `> inclusiveBit`. */
    fun clearAbove(bits: LongArray, inclusiveBit: Int) {
        if (inclusiveBit < 0) {
            bits.fill(0L)
            return
        }
        val fromWord = (inclusiveBit + 1) ushr 6
        val rem = (inclusiveBit + 1) and 63
        if (fromWord < bits.size && rem > 0) {
            bits[fromWord] = bits[fromWord] and ((1L shl rem) - 1L)
            for (w in fromWord + 1 until bits.size) bits[w] = 0L
        } else {
            for (w in fromWord until bits.size) bits[w] = 0L
        }
    }

    /** XOR [src] into [dst] word-by-word: `dst ^= src`. Both arrays must be the same length. */
    fun xorInto(dst: LongArray, src: LongArray) {
        require(dst.size == src.size) { "Packed word arrays must have the same length" }
        for (i in dst.indices) dst[i] = dst[i] xor src[i]
    }

    /**
     * Number of set bits across all words.
     * @throws ArithmeticException if the count exceeds [Int.MAX_VALUE].
     */
    fun popcount(bits: LongArray): Int {
        if (bits.size <= Int.MAX_VALUE / Long.SIZE_BITS) return countSetBits(bits)
        return checkedResult(bits.sumOf { it.countOneBits().toLong() })
    }

    /**
     * Return the lowest set-bit index, or `-1` when no bits are set.
     * @throws ArithmeticException if the index exceeds [Int.MAX_VALUE].
     */
    fun firstSet(bits: LongArray): Int {
        for (w in bits.indices) {
            if (bits[w] != 0L) return checkedResult((w.toLong() shl 6) + bits[w].countTrailingZeroBits())
        }
        return -1
    }

    /**
     * Return the highest set-bit index, or `-1` when no bits are set.
     * @throws ArithmeticException if the index exceeds [Int.MAX_VALUE].
     */
    fun lastSet(bits: LongArray): Int {
        for (w in bits.indices.reversed()) {
            if (bits[w] != 0L) return checkedResult((w.toLong() shl 6) + (63 - bits[w].countLeadingZeroBits()))
        }
        return -1
    }

    private fun checkedResult(value: Long): Int {
        if (value > Int.MAX_VALUE) throw ArithmeticException("Packed bit result exceeds Int range: $value")
        return value.toInt()
    }
}
