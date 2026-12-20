package com.eignex.util.collections

import com.eignex.util.collections.storage.PackedBits
import com.eignex.util.collections.storage.copyWordsFrom
import com.eignex.util.collections.storage.getWord
import com.eignex.util.collections.storage.setWord
import com.eignex.util.collections.storage.wordCount
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BitsTest {
    @Test
    fun `fixed bits reject indices in padding without changing the set`() {
        val bits = Bits.full(65)
        for (i in intArrayOf(65, 127, -1)) {
            assertFailsWith<IndexOutOfBoundsException> { bits.set(i) }
            assertFailsWith<IndexOutOfBoundsException> { bits[i] }
            assertFailsWith<IndexOutOfBoundsException> { bits.clear(i) }
        }
        assertFailsWith<IndexOutOfBoundsException> { Bits.of(3, intArrayOf(3)) }
        assertContentEquals(BooleanArray(65) { true }, bits.toBooleanArray())
    }

    @Test
    fun `packed xor checks both lengths before writing`() {
        val dst = longArrayOf(1L, 2L)
        for (size in listOf(1, 3)) {
            assertFailsWith<IllegalArgumentException> { PackedBits.xorInto(dst, LongArray(size) { -1L }) }
            assertContentEquals(longArrayOf(1L, 2L), dst)
        }
        PackedBits.xorInto(dst, longArrayOf(3L, 1L))
        assertContentEquals(longArrayOf(2L, 3L), dst)
    }

    @Test
    fun `packed popcount includes every bit across empty and signed words`() {
        assertEquals(0, PackedBits.popcount(longArrayOf()))
        assertEquals(0, PackedBits.popcount(LongArray(3)))
        assertEquals(67, PackedBits.popcount(longArrayOf(-1L, Long.MIN_VALUE, 3L)))
    }

    @Test
    fun `packed word writes clear final padding`() {
        for (size in intArrayOf(1, 63, 64, 65, 130)) {
            val bits = Bits(size)

            for (word in 0 until bits.wordCount) bits.setWord(word, -1L)

            assertEquals(size, bits.cardinality())
            assertContentEquals(IntArray(size) { it }, bits.toIntArray())
            assertEquals(if (size % 64 == 0) -1L else -1L ushr (64 - size % 64), bits.getWord(bits.wordCount - 1))
        }
    }

    @Test
    fun `copying a word range preserves words outside it`() {
        val source = Bits.full(130)
        val target = Bits(130)

        target.copyWordsFrom(source, 1, 2)

        assertContentEquals(IntArray(64) { it + 64 }, target.toIntArray())
        source.clear()
        assertEquals(64, target.cardinality())
    }

    @Test
    fun `set and get should round-trip across word boundaries`() {
        val b = Bits(130)
        b.set(0)
        b.set(63)
        b.set(64)
        b.set(129)
        assertTrue(b.get(0))
        assertTrue(b.get(63))
        assertTrue(b.get(64))
        assertTrue(b.get(129))
        assertFalse(b.get(1))
        assertFalse(b.get(128))
        assertEquals(4, b.cardinality())
    }

    @Test
    fun `or and andNot should combine bit sets`() {
        val a = Bits.of(10, intArrayOf(0, 2, 4, 6, 8))
        val b = Bits.of(10, intArrayOf(2, 3, 4))
        val u = a.copy().also { it.orInPlace(b) }
        assertEquals(listOf(0, 2, 3, 4, 6, 8), u.toIntArray().toList())
        val d = a.copy().also { it.andNotInPlace(b) }
        assertEquals(listOf(0, 6, 8), d.toIntArray().toList())
    }

    @Test
    fun `containsAll should follow subset semantics`() {
        val universe = Bits.full(10)
        val sub = Bits.of(10, intArrayOf(2, 5, 7))
        assertTrue(universe.containsAll(sub))
        assertFalse(sub.containsAll(universe))
        assertTrue(sub.containsAll(sub))
    }

    @Test
    fun `forEachSet should iterate in ascending order`() {
        val b = Bits.of(200, intArrayOf(199, 0, 63, 64, 100))
        val seen = mutableListOf<Int>()
        b.forEachSet { seen.add(it) }
        assertEquals(listOf(0, 63, 64, 100, 199), seen)
    }

    @Test
    fun `companion set has and clear should round-trip across words`() {
        val bits = LongArray(3)
        PackedBits.set(bits, 0)
        PackedBits.set(bits, 63)
        PackedBits.set(bits, 64)
        PackedBits.set(bits, 129)
        assertTrue(PackedBits.has(bits, 0))
        assertTrue(PackedBits.has(bits, 63))
        assertTrue(PackedBits.has(bits, 64))
        assertTrue(PackedBits.has(bits, 129))
        assertFalse(PackedBits.has(bits, 1))
        assertFalse(PackedBits.has(bits, 128))
        PackedBits.clear(bits, 64)
        assertFalse(PackedBits.has(bits, 64))
        assertTrue(PackedBits.has(bits, 63))
    }

    @Test
    fun `fillRange should set a half open range across word boundaries`() {
        val bits = LongArray(3)
        PackedBits.fillRange(bits, 61, 67)
        for (i in 0..60) assertFalse(PackedBits.has(bits, i), "bit $i")
        for (i in 61..66) assertTrue(PackedBits.has(bits, i), "bit $i")
        for (i in 67..140) assertFalse(PackedBits.has(bits, i), "bit $i")
    }

    @Test
    fun `clearBelow should clear only bits below the exclusive boundary`() {
        val bits = LongArray(3)
        PackedBits.fillRange(bits, 0, 140)
        PackedBits.clearBelow(bits, 65)
        for (i in 0..64) assertFalse(PackedBits.has(bits, i), "bit $i")
        for (i in 65..139) assertTrue(PackedBits.has(bits, i), "bit $i")
    }

    @Test
    fun `clearAbove should clear only bits above the inclusive boundary`() {
        val bits = LongArray(3)
        PackedBits.fillRange(bits, 0, 140)
        PackedBits.clearAbove(bits, 65)
        for (i in 0..65) assertTrue(PackedBits.has(bits, i), "bit $i")
        for (i in 66..139) assertFalse(PackedBits.has(bits, i), "bit $i")
    }

    @Test
    fun `clearAbove should clear all bits for every negative boundary`() {
        for (boundary in intArrayOf(Int.MIN_VALUE, -65, -64, -2, -1)) {
            val bits = longArrayOf(1L, Long.MIN_VALUE, 0x55L, -1L)

            PackedBits.clearAbove(bits, boundary)

            assertContentEquals(LongArray(bits.size), bits, "boundary $boundary")
            PackedBits.clearAbove(LongArray(0), boundary)
        }
    }

    @Test
    fun `clearAbove should preserve all bits when the boundary is Int MAX_VALUE`() {
        val bits = longArrayOf(1L, Long.MIN_VALUE, 0x55L, -1L)
        val expected = bits.copyOf()

        PackedBits.clearAbove(bits, Int.MAX_VALUE)

        assertContentEquals(expected, bits)
    }

    @Test
    fun `firstSet and lastSet should return a sentinel when empty and the extremes otherwise`() {
        val empty = LongArray(2)
        assertEquals(-1, PackedBits.firstSet(empty))
        assertEquals(-1, PackedBits.lastSet(empty))

        val bits = LongArray(3)
        PackedBits.set(bits, 5)
        PackedBits.set(bits, 73)
        PackedBits.set(bits, 130)
        assertEquals(5, PackedBits.firstSet(bits))
        assertEquals(130, PackedBits.lastSet(bits))
    }
}
