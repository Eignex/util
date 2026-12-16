package com.eignex.util.collections.cooperative

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrepareIntSwapSetTest {
    @Test
    fun `yielded construction publishes exactly one fully initialized set`() {
        val steps = prepareIntSwapSet(7, 3).toList()
        assertEquals(6, steps.size)
        assertTrue(steps.dropLast(1).all { it == null })
        val set = checkNotNull(steps.last())
        assertTrue(set.isEmpty())
        repeat(7) { assertTrue(set.add(it)) }
        repeat(7) { assertTrue(it in set) }
        assertFalse(7 in set)
        assertFailsWith<IllegalArgumentException> { set.add(7) }
    }

    @Test
    fun `small reservation preserves swap order as membership grows`() {
        val set = checkNotNull(prepareIntSwapSet(17, 3, initialElements = 0).last())

        repeat(17) { set.add(it) }
        set.remove(3)
        set.add(3)

        val expected = IntArray(17) { it }
        expected[3] = 16
        expected[16] = 3
        assertContentEquals(expected, set.toIntArray())
    }

    @Test
    fun `small reservation grows member storage within the ID capacity`() {
        val capacity = 17
        val set = checkNotNull(prepareIntSwapSet(capacity, 3, initialElements = 0).last())

        assertTrue(set.primitiveCapacityBytesInternal < 2L * capacity * Int.SIZE_BYTES)
        repeat(capacity) { set.add(it) }

        assertEquals(2L * capacity * Int.SIZE_BYTES, set.primitiveCapacityBytesInternal)
    }
}
