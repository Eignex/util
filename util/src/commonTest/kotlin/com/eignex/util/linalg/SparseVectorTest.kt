package com.eignex.util.linalg

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class SparseVectorTest {
    @Test
    fun `of copies ordered inputs and still combines adjacent duplicates`() {
        val indices = intArrayOf(0, 2)
        val values = doubleArrayOf(-0.0, 3.0)
        val vector = SparseVector.of(3, indices, values)
        indices[0] = 2
        values[0] = 4.0
        assertContentEquals(intArrayOf(0, 2), vector.indices)
        assertContentEquals(doubleArrayOf(-0.0, 3.0), vector.values)
        assertContentEquals(doubleArrayOf(7.0), SparseVector.of(3, indices, values).values)
    }

    @Test
    fun `of sorts indices and sums duplicate entries`() {
        val v = SparseVector.of(
            size = 5,
            indices = intArrayOf(3, 1, 3, 0),
            values = doubleArrayOf(2.0, -4.0, 5.0, 1.5),
        )

        assertEquals(3, v.nnz)
        assertContentEquals(intArrayOf(0, 1, 3), v.copyIndices())
        assertContentEquals(doubleArrayOf(1.5, -4.0, 0.0, 7.0, 0.0), v.toDoubleArray())
        assertEquals(7.0, v[3])
        assertEquals(0.0, v[2])
    }

    @Test
    fun `set updates existing slots and splices absent entries in sorted order`() {
        val v = SparseVector.wrap(4, intArrayOf(1, 3), doubleArrayOf(2.0, 4.0))

        v[1] = 9.0
        v[2] = 0.0
        v[0] = -1.0

        assertEquals(4, v.nnz)
        assertContentEquals(intArrayOf(0, 1, 2, 3), v.copyIndices())
        assertContentEquals(doubleArrayOf(-1.0, 9.0, 0.0, 4.0), v.toDoubleArray())
    }

    @Test
    fun `forEachStored and copy preserve sparse structure`() {
        val v = SparseVector.wrap(5, intArrayOf(1, 4), doubleArrayOf(0.0, 3.0))
        val visited = mutableListOf<Pair<Int, Double>>()

        v.forEachStored { i, value -> visited += i to value }
        val copied = v.copy()
        v[4] = 8.0

        assertEquals(listOf(1 to 0.0, 4 to 3.0), visited)
        assertEquals(3.0, copied[4])
        assertNotEquals(v, copied)
    }

    @Test
    fun `wrap rejects unsorted duplicate or out of range indices`() {
        assertFailsWith<IllegalArgumentException> {
            SparseVector.wrap(3, intArrayOf(2, 1), doubleArrayOf(1.0, 2.0))
        }
        assertFailsWith<IllegalArgumentException> {
            SparseVector.wrap(3, intArrayOf(1, 1), doubleArrayOf(1.0, 2.0))
        }
        assertFailsWith<IllegalArgumentException> {
            SparseVector.wrap(3, intArrayOf(3), doubleArrayOf(1.0))
        }
        assertFailsWith<IndexOutOfBoundsException> {
            SparseVector.wrap(3, intArrayOf(0), doubleArrayOf(1.0))[3]
        }
    }
}
