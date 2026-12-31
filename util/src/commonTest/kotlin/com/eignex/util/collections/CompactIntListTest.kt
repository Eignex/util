package com.eignex.util.collections

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CompactIntListTest {
    @Test
    fun `range traverses primitive indices in order`() {
        val indices = CompactIntList.range(5)
        val visited = IntArrayList()

        indices.forEachValue(visited::add)

        assertEquals(listOf(0, 1, 2, 3, 4), List(visited.size) { visited[it] })
    }

    @Test
    fun `range with start offset exposes contiguous bounds`() {
        val indices = CompactIntList.range(3, 4)

        assertTrue(indices.isContiguous)
        assertEquals(3, indices.rangeStart)
        assertEquals(7, indices.rangeEndExclusive)
        assertEquals(listOf(3, 4, 5, 6), indices)
        assertEquals(0, CompactIntList.range(3, 0).size)
    }

    @Test
    fun `range rejects invalid bounds`() {
        assertFailsWith<IllegalArgumentException> { CompactIntList.range(-1) }
        assertFailsWith<IllegalArgumentException> { CompactIntList.range(-1, 2) }
        assertFailsWith<IllegalArgumentException> { CompactIntList.range(Int.MAX_VALUE, 1) }
    }

    @Test
    fun `range checks whether all indices fall within a bound`() {
        val indices = CompactIntList.range(5)

        assertTrue(indices.allInRange(5))
        assertFalse(indices.allInRange(4))
    }

    @Test
    fun `range membership accepts elements in the run and rejects values outside`() {
        val indices = CompactIntList.range(5)

        assertTrue(indices.containsValue(0))
        assertTrue(indices.containsValue(4))
        assertTrue(4 in indices)
        assertFalse(indices.containsValue(-1))
        assertFalse(indices.containsValue(5))
    }

    @Test
    fun `snapshot reuses an existing CompactIntList instance`() {
        val run = CompactIntList.snapshot(listOf(2, 3, 4))

        assertSame(run, CompactIntList.snapshot(run))
    }

    @Test
    fun `snapshot copies primitive arrays defensively`() {
        val raw = intArrayOf(1, 4, 7)
        val snapshot = CompactIntList.snapshot(raw)
        raw[1] = 99

        assertEquals(listOf(1, 4, 7), snapshot)
        assertEquals(4, snapshot.valueAt(1))
    }

    @Test
    fun `snapshot collapses a contiguous list into a contiguous run`() {
        val run = CompactIntList.snapshot(listOf(2, 3, 4))

        assertTrue(run.isContiguous)
        assertEquals(2, run.rangeStart)
        assertEquals(5, run.rangeEndExclusive)
        assertEquals(listOf(2, 3, 4), run)
    }

    @Test
    fun `snapshot checks range bounds and membership on a contiguous run`() {
        val run = CompactIntList.snapshot(listOf(2, 3, 4))

        assertTrue(run.allInRange(5))
        assertFalse(run.allInRange(4))
        assertTrue(run.containsValue(3))
        assertFalse(run.containsValue(1))
        assertFalse(run.containsValue(5))
    }

    @Test
    fun `snapshot checks membership and bounds on sorted and unsorted non-contiguous indices`() {
        val sorted = CompactIntList.snapshot(listOf(1, 4, 7))
        assertTrue(sorted.containsValue(4))
        assertFalse(sorted.containsValue(3))
        assertTrue(sorted.allInRange(8))
        assertFalse(sorted.allInRange(7))

        val unsorted = CompactIntList.snapshot(listOf(4, 1, 7))
        assertTrue(unsorted.containsValue(1))
        assertTrue(unsorted.containsValue(7))
        assertFalse(unsorted.containsValue(2))
    }

    @Test
    fun `snapshot keeps negative boundary and duplicate lists non-contiguous`() {
        val negative = CompactIntList.snapshot(listOf(-1, 0))
        assertFalse(negative.isContiguous)
        assertFalse(negative.allInRange(2))

        val boundary = CompactIntList.snapshot(listOf(Int.MAX_VALUE))
        assertFalse(boundary.isContiguous)
        assertFalse(boundary.allInRange(Int.MAX_VALUE))

        val duplicate = CompactIntList.snapshot(listOf(0, 0))
        assertFalse(duplicate.isContiguous)
        assertEquals(listOf(0, 0), duplicate)
    }

    @Test
    fun `select collapses contiguous runs and preserves sparse selections`() {
        val empty = CompactIntList.select(4) { false }
        assertTrue(empty.isEmpty())
        assertTrue(empty.allInRange(0))

        val slice = CompactIntList.select(6) { it in 2..4 }
        assertTrue(slice.isContiguous)
        assertEquals(listOf(2, 3, 4), slice)

        val sparse = CompactIntList.select(6) { it % 2 == 0 }
        assertFalse(sparse.isContiguous)
        assertEquals(listOf(0, 2, 4), sparse)
        assertTrue(sparse.containsValue(2))
        assertFalse(sparse.containsValue(3))
    }

    @Test
    fun `valueAt rejects out-of-bounds indices`() {
        val list = CompactIntList.range(3)
        assertFailsWith<IndexOutOfBoundsException> { list.valueAt(-1) }
        assertFailsWith<IndexOutOfBoundsException> { list.valueAt(3) }
    }
}
