package com.eignex.util.collections

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LongArrayListTest {
    @Test
    fun `lower bound returns the first qualifying live index`() {
        val list = LongArrayList(8)
        assertEquals(0, list.lowerBound(0))
        val large = 1L shl 45
        list.addAll(longArrayOf(Long.MIN_VALUE, large, large, Long.MAX_VALUE, -1))
        list.truncateTo(4)
        assertEquals(0, list.lowerBound(Long.MIN_VALUE))
        assertEquals(1, list.lowerBound(large))
        assertEquals(3, list.lowerBound(large + 1))
        assertEquals(3, list.lowerBound(Long.MAX_VALUE))
        list.truncateTo(3)
        assertEquals(3, list.lowerBound(Long.MAX_VALUE))
    }


    @Test
    fun `range and list appends copy only live values even across self growth`() {
        val list = LongArrayList(2)
        list.addAll(longArrayOf(7, Long.MIN_VALUE, Long.MAX_VALUE, 8), 1, 3)
        list.addAll(list)
        assertContentEquals(
            longArrayOf(Long.MIN_VALUE, Long.MAX_VALUE, Long.MIN_VALUE, Long.MAX_VALUE),
            list.toLongArray(),
        )
        list.truncateTo(1)
        list.addAll(list)
        val copy = LongArrayList()
        copy.addAll(list)
        list.clear()
        assertContentEquals(longArrayOf(Long.MIN_VALUE, Long.MIN_VALUE), copy.toLongArray())
    }

    @Test
    fun `invalid ranges leave existing values unchanged`() {
        val list = LongArrayList(1).apply { add(7) }
        val values = longArrayOf(1, 2)
        assertFailsWith<IndexOutOfBoundsException> { list.addAll(values, -1, 1) }
        assertFailsWith<IndexOutOfBoundsException> { list.addAll(values, 0, Int.MAX_VALUE) }
        assertFailsWith<IllegalArgumentException> { list.addAll(values, 2, 1) }
        assertContentEquals(longArrayOf(7), list.toLongArray())
    }

    @Test
    fun `sorting leaves the unused suffix out of both orders`() {
        val list = LongArrayList()
        list.sort()
        list.addAll(longArrayOf(5, -1, 2, -8))
        list.truncateTo(3)
        list.sort()
        assertContentEquals(longArrayOf(-1, 2, 5), list.toLongArray())
        list.sort(descending = true)
        assertContentEquals(longArrayOf(5, 2, -1), list.toLongArray())
    }

    @Test
    fun `invalid indices and truncation leave the list unchanged`() {
        for (values in listOf(longArrayOf(), longArrayOf(10, 20, 30))) {
            val list = LongArrayList(8).apply { values.forEach { add(it) } }
            for (index in listOf(-1, values.size, values.size + 1, Int.MAX_VALUE)) {
                assertFailsWith<IndexOutOfBoundsException> { list[index] }
                assertFailsWith<IndexOutOfBoundsException> { list[index] = 99 }
                assertFailsWith<IndexOutOfBoundsException> { list.removeAtSwap(index) }
                assertEquals(values.toList(), list.toLongArray().toList())
                assertEquals(values.size, list.size)
            }
            for (index in listOf(-1, values.size + 1, Int.MAX_VALUE)) {
                assertFailsWith<IndexOutOfBoundsException> { list.insertAt(index, 99) }
                assertEquals(values.toList(), list.toLongArray().toList())
                assertEquals(values.size, list.size)
            }
            for (size in listOf(-1, Int.MIN_VALUE)) {
                assertFailsWith<IllegalArgumentException> { list.truncateTo(size) }
                assertEquals(values.toList(), list.toLongArray().toList())
                assertEquals(values.size, list.size)
            }
            list.insertAt(list.size, 99)
            assertEquals(values.toList() + 99L, list.toLongArray().toList())
        }
    }

    @Test
    fun `add should grow past initial capacity and preserve order`() {
        val list = LongArrayList(initialCapacity = 2)
        for (i in 0 until 100) list.add(i * 3_000_000_000L)
        assertEquals(100, list.size)
        for (i in 0 until 100) assertEquals(i * 3_000_000_000L, list[i])
    }

    @Test
    fun `removeAtSwap should swap the tail into the gap`() {
        val list = LongArrayList()
        for (v in longArrayOf(10, 20, 30, 40)) list.add(v)
        list.removeAtSwap(1)
        assertEquals(3, list.size)
        assertEquals(listOf(10L, 40L, 30L), list.toLongArray().toList())
    }

    @Test
    fun `removeValueSwap should remove the first occurrence and report presence`() {
        val list = LongArrayList()
        for (v in longArrayOf(5, 7, 5, 9)) list.add(v)
        assertTrue(list.removeValueSwap(5))
        assertEquals(3, list.size)
        assertEquals(listOf(9L, 7L, 5L), list.toLongArray().toList())
        assertFalse(list.removeValueSwap(42))
    }

    @Test
    fun `insertAt should shift the tail right`() {
        val list = LongArrayList()
        for (v in longArrayOf(1, 2, 3)) list.add(v)
        list.insertAt(1, 99)
        assertEquals(listOf(1L, 99L, 2L, 3L), list.toLongArray().toList())
    }

    @Test
    fun `truncateTo should drop the suffix and be a no-op when not shrinking`() {
        val list = LongArrayList()
        for (v in 0L until 6L) list.add(v)
        list.truncateTo(3)
        assertEquals(listOf(0L, 1L, 2L), list.toLongArray().toList())
        list.truncateTo(10)
        assertEquals(3, list.size)
    }

    @Test
    fun `indexOf contains last toSet and clear should reflect the live elements`() {
        val list = LongArrayList()
        for (v in longArrayOf(4, 4, 8)) list.add(v)
        assertEquals(0, list.indexOf(4))
        assertEquals(-1, list.indexOf(99))
        assertTrue(list.contains(8))
        assertEquals(8L, list.last())
        assertEquals(setOf(4L, 8L), list.toSet())
        list.clear()
        assertTrue(list.isEmpty())
    }

    @Test
    fun `sort should order ascending and descending including values beyond Int range`() {
        val list = LongArrayList()
        for (v in longArrayOf(3, -10_000_000_000L, 0, 9_000_000_000L, -3)) list.add(v)
        list.sort()
        assertEquals(listOf(-10_000_000_000L, -3L, 0L, 3L, 9_000_000_000L), list.toLongArray().toList())
        list.sort(descending = true)
        assertEquals(listOf(9_000_000_000L, 3L, 0L, -3L, -10_000_000_000L), list.toLongArray().toList())
    }

    @Test
    fun `forEach should visit every element in order`() {
        val list = LongArrayList()
        for (v in longArrayOf(2, 4, 6)) list.add(v)
        val seen = ArrayList<Long>()
        list.forEach { seen.add(it) }
        assertEquals(listOf(2L, 4L, 6L), seen)
    }
}
