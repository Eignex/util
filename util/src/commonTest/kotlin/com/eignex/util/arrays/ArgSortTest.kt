package com.eignex.util.arrays

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ArgSortTest {
    @Test
    fun `ordered keys with ties should need only adjacent comparisons`() {
        val order = IntArray(50) { -1 }
        val scratch = IntArray(50) { -2 }
        var comparisons = 0
        val result = argsortBy(49, order, scratch) { a, b ->
            comparisons++
            (a / 3).compareTo(b / 3)
        }

        assertContentEquals(IntArray(49) { it }, result.copyOf(49))
        assertEquals(48, comparisons)
        assertEquals(-1, order[49])
        assertContentEquals(IntArray(50) { -2 }, scratch)
    }

    @Test
    fun `late inversions should merge stably across partial runs`() {
        for (n in listOf(0, 1, 15, 16, 17, 31, 32, 33, 65)) {
            val keys = IntArray(n) { if (it == n - 1) 0 else it / 2 }
            val result = argsortBy(n) { a, b -> keys[a].compareTo(keys[b]) }
            assertContentEquals(keys.indices.sortedBy { keys[it] }.toIntArray(), result)
        }
    }

    @Test
    fun `partial merge runs preserve stable ties and unused buffer entries`() {
        for (n in 0..129) {
            val order = IntArray(n + 1) { -1 }
            val scratch = IntArray(n + 1) { -2 }
            val keys = IntArray(n) { (it * 13) % 17 }
            val result = argsortBy(n, order, scratch) { a, b -> keys[a] - keys[b] }
            assertContentEquals(keys.indices.sortedBy { keys[it] }.toIntArray(), result.copyOf(n))
            assertContentEquals(intArrayOf(-1, -2), intArrayOf(order[n], scratch[n]))
        }
    }

    @Test
    fun `caller buffers should retain stable ordering across changing logical lengths`() {
        val order = IntArray(9) { -1 }
        val scratch = IntArray(9) { -1 }
        val keys = doubleArrayOf(2.0, -0.0, 2.0, 0.0, -3.0, Double.NaN, 2.0, -3.0, 1.0)

        for (size in listOf(9, 0, 1, 4, 2, 7, 9)) {
            val actual = argsortBy(size, order, scratch) { a, b -> keys[a].compareTo(keys[b]) }

            val expected = (0 until size).sortedWith(compareBy { keys[it] }).toIntArray()
            assertContentEquals(expected, actual.copyOf(size))
        }
    }

    @Test
    fun `invalid logical lengths should preserve caller buffers`() {
        for (size in listOf(-1, 4)) {
            val order = intArrayOf(7, 8, 9)
            val scratch = intArrayOf(4, 5, 6)

            assertFailsWith<IllegalArgumentException> { argsortBy(size, order, scratch) { a, b -> a - b } }

            assertContentEquals(intArrayOf(7, 8, 9), order)
            assertContentEquals(intArrayOf(4, 5, 6), scratch)
        }
    }

    @Test
    fun `aliased or insufficient scratch should be rejected before mutation`() {
        val order = intArrayOf(7, 8, 9)
        for (scratch in listOf(order, intArrayOf(4, 5))) {
            assertFailsWith<IllegalArgumentException> { argsortBy(3, order, scratch) { a, b -> a - b } }

            assertContentEquals(intArrayOf(7, 8, 9), order)
        }
    }
}
