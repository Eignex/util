package com.eignex.util.arrays

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SortingAndPartitionTest {
    @Test
    fun `stableMergeSort preserves equal-key order and invokes placed callback`() {
        val keys = intArrayOf(2, 1, 2, 0, 1, 2)
        val ids = IntArray(keys.size) { it }
        val scratch = IntArray(keys.size)
        var placements = 0

        val sorted = stableMergeSort(ids, scratch, { l, r -> keys[l] <= keys[r] }) { placements++ }

        assertContentEquals(intArrayOf(3, 1, 4, 0, 2, 5), sorted)
        assertEquals(18, placements)
    }

    @Test
    fun `stableMergeSort rejects mismatched or aliased scratch`() {
        val ids = intArrayOf(2, 1)
        assertFailsWith<IllegalArgumentException> { stableMergeSort(ids, IntArray(1), { l, r -> l <= r }) }
        assertFailsWith<IllegalArgumentException> { stableMergeSort(ids, ids, { l, r -> l <= r }) }
    }

    @Test
    fun `partitionPoint handles empty negative and large ranges`() {
        assertEquals(5, partitionPoint(5, 5) { true })
        assertEquals(0, partitionPoint(0, 5) { false })
        assertEquals(5, partitionPoint(0, 5) { true })
        assertEquals(3, partitionPoint(0, 5) { it < 3 })
        assertEquals(-2, partitionPoint(-5, 3) { it < -2 })
        assertEquals(Int.MAX_VALUE - 1, partitionPoint(Int.MAX_VALUE - 3, Int.MAX_VALUE) { it < Int.MAX_VALUE - 1 })
        assertFailsWith<IllegalArgumentException> { partitionPoint(4, 3) { true } }
    }
}
