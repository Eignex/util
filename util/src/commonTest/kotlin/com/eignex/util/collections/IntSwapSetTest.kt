package com.eignex.util.collections

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IntSwapSetTest {
    @Test
    fun `values outside the supported range are absent`() {
        val set: MutableIntSet = IntSwapSet(4)

        for (value in listOf(Int.MIN_VALUE, -1, 4, Int.MAX_VALUE)) {
            assertFalse(value in set)
            assertFalse(set.remove(value))
        }
    }

    @Test
    fun `adding outside the supported range leaves membership unchanged`() {
        val set: MutableIntSet = IntSwapSet(4)
        set.add(1)

        assertFailsWith<IllegalArgumentException> { set.add(4) }

        assertEquals(1, set.size)
        assertTrue(1 in set)
    }

    @Test
    fun `add should make an element contained`() {
        val s = IntSwapSet(8)
        assertTrue(s.add(3))
        assertTrue(s.add(5))
        assertFalse(s.add(3))
        assertTrue(s.contains(3))
        assertTrue(s.contains(5))
        assertFalse(s.contains(0))
        assertEquals(2, s.size)
    }

    @Test
    fun `remove should keep the remaining contents`() {
        val s = IntSwapSet(8)
        listOf(1, 4, 7, 2).forEach { s.add(it) }
        assertTrue(s.remove(4))
        assertFalse(s.contains(4))
        assertFalse(s.remove(4))
        assertEquals(setOf(1, 7, 2), s.toIntArray().toSet())
    }

    @Test
    fun `random should draw from members`() {
        val s = IntSwapSet(16)
        listOf(2, 5, 9).forEach { s.add(it) }
        val rng = Random(42)
        repeat(50) { assertTrue(s.random(rng) in setOf(2, 5, 9)) }
    }

    @Test
    fun `compact removal should preserve swap order across member pages`() {
        val members = (0 until 4097).map { it * 2 } + listOf(8193, 63)
        val dense = IntSwapSet(8194)
        val compact = IntSwapSet.compact(8194)
        for (member in members) {
            assertEquals(dense.add(member), compact.add(member))
        }

        for (member in listOf(2, 8192, 8193, 63, 2)) {
            assertEquals(dense.remove(member), compact.remove(member))
        }

        assertContentEquals(dense.toIntArray(), compact.toIntArray())
    }

    @Test
    fun `compact clear should discard the old inverse positions`() {
        val set = IntSwapSet.compact(130)
        for (member in intArrayOf(129, 64, 63, 0)) set.add(member)
        set.clear()

        assertFalse(set.remove(129))
        assertTrue(set.add(129))
        assertTrue(set.add(0))
        assertTrue(set.remove(0))
        assertContentEquals(intArrayOf(129), set.toIntArray())
    }

    @Test
    fun `compact membership storage should follow occupancy`() {
        val capacity = 1_000_000
        val set = IntSwapSet.compact(capacity)
        set.add(capacity - 1)

        assertTrue(set.primitiveCapacityBytesInternal < capacity)
    }
}
