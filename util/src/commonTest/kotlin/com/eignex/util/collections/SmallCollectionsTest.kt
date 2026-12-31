package com.eignex.util.collections

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GenerationMarksTest {
    @Test
    fun `clear discards previous marks without affecting later additions`() {
        val marks = GenerationMarks(4)
        assertTrue(marks.add(1))
        assertFalse(marks.add(1))
        assertTrue(1 in marks)

        marks.clear()

        assertFalse(1 in marks)
        assertTrue(marks.add(1))
        assertTrue(1 in marks)
        marks.remove(1)
        assertFalse(1 in marks)
    }

    @Test
    fun `ensureCapacity preserves current marks and leaves grown entries unmarked`() {
        val marks = GenerationMarks(2)
        assertTrue(marks.add(1))

        marks.ensureCapacity(6)

        assertTrue(1 in marks)
        assertFalse(0 in marks)
        assertFalse(5 in marks)
        assertTrue(marks.add(5))
        assertTrue(5 in marks)
    }

    @Test
    fun `clear wipes stale marks when generation wraps at Int MAX_VALUE`() {
        val marks = GenerationMarks(4)
        assertTrue(marks.add(1))
        marks.generation = Int.MAX_VALUE
        assertFalse(1 in marks)
        assertTrue(marks.add(2))

        marks.clear()

        assertFalse(0 in marks)
        assertFalse(1 in marks)
        assertFalse(2 in marks)
        assertTrue(marks.add(1))
        assertFalse(marks.add(1))
    }

    @Test
    fun `negative size is rejected`() {
        assertFailsWith<IllegalArgumentException> { GenerationMarks(-1) }
    }
}

class CountBucketsTest {
    @Test
    fun `moving and removing members preserves bucket membership`() {
        val buckets = CountBuckets(4)
        buckets.move(0, 2)
        buckets.move(1, 2)
        buckets.move(2, 2)
        buckets.remove(1)
        buckets.move(0, 1)
        buckets.move(0, 1)

        assertTrue(buckets.isActive(0))
        assertFalse(buckets.isActive(1))
        assertEquals(2, buckets.first(2))
        assertEquals(-1, buckets.next(2))
        assertEquals(0, buckets.first(1))
        assertEquals(-1, buckets.next(0))

        buckets.remove(2)
        buckets.remove(2)
        buckets.move(2, 0)
        assertEquals(-1, buckets.first(2))
        assertEquals(2, buckets.first(0))

        buckets.reset()
        assertFalse(buckets.isActive(0))
        assertEquals(-1, buckets.first(0))
    }
}

class IntervalUnionTest {
    @Test
    fun `mergeIntervals coalesces overlapping and adjacent intervals including Long MAX_VALUE`() {
        val rawLo = LongArrayList().apply {
            add(10L)
            add(1L)
            add(4L)
            add(Long.MAX_VALUE - 1L)
            add(Long.MAX_VALUE)
        }
        val rawHi = LongArrayList().apply {
            add(12L)
            add(3L)
            add(6L)
            add(Long.MAX_VALUE)
            add(Long.MAX_VALUE)
        }
        var visits = 0
        val union = mergeIntervals(rawLo, rawHi) { visits++ }

        assertEquals(4, visits)
        assertEquals(3, union.size)
        assertEquals(listOf(1L, 10L, Long.MAX_VALUE - 1L), List(union.size) { union.lo[it] })
        assertEquals(listOf(6L, 12L, Long.MAX_VALUE), List(union.size) { union.hi[it] })
        assertTrue(union.covers(2L, 5L))
        assertFalse(union.covers(5L, 10L))
        assertTrue(union.covers(Long.MAX_VALUE - 1L, Long.MAX_VALUE))
        assertFalse(union.covers(Long.MIN_VALUE, 0L))
    }
}
