package com.eignex.util.collections

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IntArrayListTest {

    @Test
    fun `range and list appends copy only live values even across self growth`() {
        val list = IntArrayList(2)
        list.addAll(intArrayOf(7, Int.MIN_VALUE, Int.MAX_VALUE, 8), 1, 3)
        list.addAll(list)
        assertContentEquals(
            intArrayOf(Int.MIN_VALUE, Int.MAX_VALUE, Int.MIN_VALUE, Int.MAX_VALUE),
            list.toIntArray(),
        )
        list.truncateTo(1)
        list.addAll(list)
        val copy = IntArrayList()
        copy.addAll(list)
        list.clear()
        assertContentEquals(intArrayOf(Int.MIN_VALUE, Int.MIN_VALUE), copy.toIntArray())
    }

    @Test
    fun `invalid ranges leave existing values unchanged`() {
        val list = IntArrayList(1).apply { add(7) }
        val values = intArrayOf(1, 2)
        assertFailsWith<IndexOutOfBoundsException> { list.addAll(values, -1, 1) }
        assertFailsWith<IndexOutOfBoundsException> { list.addAll(values, 0, Int.MAX_VALUE) }
        assertFailsWith<IllegalArgumentException> { list.addAll(values, 2, 1) }
        assertContentEquals(intArrayOf(7), list.toIntArray())
    }

    @Test
    fun `sorting leaves the unused suffix out of both orders`() {
        val list = IntArrayList()
        list.sort()
        list.addAll(intArrayOf(5, -1, 2, -8))
        list.truncateTo(3)
        list.sort()
        assertContentEquals(intArrayOf(-1, 2, 5), list.toIntArray())
        list.sort(descending = true)
        assertContentEquals(intArrayOf(5, 2, -1), list.toIntArray())
    }

    @Test
    fun `invalid indices and truncation leave the list unchanged`() {
        for (values in listOf(intArrayOf(), intArrayOf(10, 20, 30))) {
            val list = IntArrayList(8).apply { addAll(values) }
            for (index in listOf(-1, values.size, values.size + 1, Int.MAX_VALUE)) {
                assertFailsWith<IndexOutOfBoundsException> { list[index] }
                assertFailsWith<IndexOutOfBoundsException> { list[index] = 99 }
                assertFailsWith<IndexOutOfBoundsException> { list.removeAtSwap(index) }
                assertEquals(values.toList(), list.toIntArray().toList())
                assertEquals(values.size, list.size)
            }
            for (index in listOf(-1, values.size + 1, Int.MAX_VALUE)) {
                assertFailsWith<IndexOutOfBoundsException> { list.insertAt(index, 99) }
                assertEquals(values.toList(), list.toIntArray().toList())
                assertEquals(values.size, list.size)
            }
            for (size in listOf(-1, Int.MIN_VALUE)) {
                assertFailsWith<IllegalArgumentException> { list.truncateTo(size) }
                assertEquals(values.toList(), list.toIntArray().toList())
                assertEquals(values.size, list.size)
            }
            list.insertAt(list.size, 99)
            assertEquals(values.toList() + 99, list.toIntArray().toList())
        }
    }

    @Test
    fun `add should grow past initial capacity and preserve order`() {
        val list = IntArrayList(initialCapacity = 2)
        for (i in 0 until 100) list.add(i * 3)
        assertEquals(100, list.size)
        for (i in 0 until 100) assertEquals(i * 3, list[i])
        assertEquals(IntArray(100) { it * 3 }.toList(), list.toIntArray().toList())
    }

    @Test
    fun `bulk append should preserve the live prefix after truncation and growth`() {
        val list = IntArrayList(initialCapacity = 2)
        list.addAll(intArrayOf(1, 2, 3))
        list.truncateTo(1)
        list.addAll(intArrayOf())
        list.addAll(intArrayOf(4, 5, 6, 7))
        assertEquals(listOf(1, 4, 5, 6, 7), list.toIntArray().toList())
    }

    @Test
    fun `removeAtSwap should swap the tail into the gap`() {
        val list = IntArrayList()
        for (v in intArrayOf(10, 20, 30, 40)) list.add(v)
        list.removeAtSwap(1)
        assertEquals(3, list.size)
        assertEquals(listOf(10, 40, 30), list.toIntArray().toList())
    }

    @Test
    fun `removeValueSwap should swap-remove the first occurrence and report presence`() {
        val list = IntArrayList()
        for (v in intArrayOf(5, 7, 5, 9)) list.add(v)
        assertTrue(list.removeValueSwap(5))
        assertEquals(3, list.size)
        assertEquals(listOf(9, 7, 5), list.toIntArray().toList())
        assertFalse(list.removeValueSwap(42))
        assertEquals(3, list.size)
    }

    @Test
    fun `truncateTo should drop the suffix and be a no-op when not shrinking`() {
        val list = IntArrayList()
        for (v in 0 until 6) list.add(v)
        list.truncateTo(3)
        assertEquals(listOf(0, 1, 2), list.toIntArray().toList())
        list.truncateTo(10)
        assertEquals(3, list.size)
    }

    @Test
    fun `indexOf contains last and toSet should reflect the live elements`() {
        val list = IntArrayList()
        for (v in intArrayOf(4, 4, 8)) list.add(v)
        assertEquals(0, list.indexOf(4))
        assertEquals(-1, list.indexOf(99))
        assertTrue(list.contains(8))
        assertFalse(list.contains(99))
        assertEquals(8, list.last())
        assertEquals(setOf(4, 8), list.toSet())
    }

    @Test
    fun `sortByIntKey should order by key ascending and descending with negative values`() {
        val list = IntArrayList()
        for (v in intArrayOf(-3, 7, 0, -10, 4)) list.add(v)
        list.sortByIntKey { it }
        assertEquals(listOf(-10, -3, 0, 4, 7), list.toIntArray().toList())
        list.sortByIntKey(descending = true) { it }
        assertEquals(listOf(7, 4, 0, -3, -10), list.toIntArray().toList())
    }

    @Test
    fun `sortByIntKey should sort by an external key and break ties by element order`() {
        val weights = intArrayOf(10, 5, 10, 5, 7)
        val list = IntArrayList()
        for (id in 0 until 5) list.add(id)
        list.sortByIntKey { weights[it] }
        assertEquals(listOf(1, 3, 4, 0, 2), list.toIntArray().toList())
        list.sortByIntKey(descending = true) { weights[it] }
        assertEquals(listOf(2, 0, 4, 3, 1), list.toIntArray().toList())
    }

    @Test
    fun `lowerBound should return the first index not below the element`() {
        val ascending = listOfInts(2, 4, 6, 9, 13, 15)
        for (k in -2..18) {
            val expected = (0 until ascending.size).firstOrNull { ascending[it] >= k } ?: ascending.size
            assertEquals(expected, ascending.lowerBound(k), "lowerBound($k)")
        }
        assertEquals(0, IntArrayList().lowerBound(5))
    }

    @Test
    fun `lowerBoundDescending should return the first index not above the element`() {
        val descending = listOfInts(15, 9, 9, 9, 6, 4, 4, 2)
        for (k in -2..18) {
            val expected = (0 until descending.size).firstOrNull { descending[it] <= k } ?: descending.size
            assertEquals(expected, descending.lowerBoundDescending(k), "lowerBoundDescending($k)")
        }
        assertEquals(0, IntArrayList().lowerBoundDescending(5))
    }

    @Test
    fun `lowerBound should respect the live size not the backing capacity`() {
        val list = listOfInts(1, 3, 5, 7, 9)
        list.truncateTo(3)
        assertEquals(3, list.lowerBound(6))
        assertEquals(2, list.lowerBound(5))
    }

    private fun listOfInts(vararg v: Int): IntArrayList = IntArrayList().apply { addAll(v) }
}
