package com.eignex.util.linalg

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DenseMatrixTest {
    @Test
    fun `copyFrom handles overlapping contiguous views in either direction`() {
        val data = DoubleArray(8) { it.toDouble() }
        val left = DenseMatrix.wrap(2, 3, data)
        val right = DenseMatrix.wrap(2, 3, data, offset = 2)
        right.copyFrom(left)
        assertContentEquals(doubleArrayOf(0.0, 1.0, 0.0, 1.0, 2.0, 3.0, 4.0, 5.0), data)
        left.copyFrom(right)
        assertContentEquals(doubleArrayOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 4.0, 5.0), data)
    }

    @Test
    fun `copyFrom preserves unread sparse values in a shared padded buffer`() {
        val buffer = doubleArrayOf(7.0, 8.0, 9.0, 10.0, 11.0, 12.0)
        val source = SparseMatrix.wrap(2, 2, intArrayOf(0, 1, 3), intArrayOf(1, 0, 1), buffer)
        val target = DenseMatrix.wrap(2, 2, buffer, offset = 1, leadingDimension = 3)

        target.copyFrom(source)

        assertContentEquals(doubleArrayOf(7.0, 0.0, 7.0, 10.0, 8.0, 9.0), buffer)
    }

    @Test
    fun `ofRows uses column major layout and transpose swaps dimensions`() {
        val m = DenseMatrix.ofRows(
            arrayOf(
                doubleArrayOf(1.0, 2.0, 3.0),
                doubleArrayOf(4.0, 5.0, 6.0),
            ),
        )

        assertEquals(2, m.rows)
        assertEquals(3, m.cols)
        assertContentEquals(doubleArrayOf(1.0, 4.0, 2.0, 5.0, 3.0, 6.0), m.values)

        val t = m.transpose()
        assertEquals(3, t.rows)
        assertEquals(2, t.cols)
        assertEquals(3.0, t[2, 0])
        assertEquals(4.0, t[0, 1])
    }

    @Test
    fun `view and columnView borrow storage without copying`() {
        val m = DenseMatrix.diagonal(3, 2.0)
        val sub = m.view(rowOffset = 1, columnOffset = 1, rows = 2, cols = 2)
        sub[0, 1] = 7.0

        assertEquals(7.0, m[1, 2])
        assertContentEquals(doubleArrayOf(0.0, 7.0, 2.0), m.columnView(2).toDoubleArray())
        assertEquals(DenseMatrix.ofRows(arrayOf(doubleArrayOf(2.0, 7.0), doubleArrayOf(0.0, 2.0))), sub.copy())
    }

    @Test
    fun `copyFrom handles aliased views and sparse sources`() {
        val m = DenseMatrix.ofRows(
            arrayOf(
                doubleArrayOf(1.0, 2.0, 3.0),
                doubleArrayOf(4.0, 5.0, 6.0),
                doubleArrayOf(7.0, 8.0, 9.0),
            ),
        )
        m.view(rowOffset = 1, columnOffset = 1, rows = 2, cols = 2)
            .copyFrom(m.view(rowOffset = 0, columnOffset = 0, rows = 2, cols = 2))

        assertEquals(1.0, m[1, 1])
        assertEquals(2.0, m[1, 2])
        assertEquals(4.0, m[2, 1])
        assertEquals(5.0, m[2, 2])

        val sparse = SparseMatrix.ofColumns(2, 2, listOf(listOf(1 to 9.0), listOf(0 to -3.0)))
        val dest = DenseMatrix.diagonal(2, 5.0)
        dest.copyFrom(sparse)
        assertEquals(0.0, dest[0, 0])
        assertEquals(9.0, dest[1, 0])
        assertEquals(-3.0, dest[0, 1])
        assertEquals(0.0, dest[1, 1])
    }

    @Test
    fun `bounds checks reject invalid shapes and views`() {
        assertFailsWith<IllegalArgumentException> { DenseMatrix.zero(-1, 2) }
        assertFailsWith<IllegalArgumentException> { DenseMatrix.wrap(2, 2, DoubleArray(3)) }
        assertFailsWith<IndexOutOfBoundsException> { DenseMatrix.zero(2, 2)[2, 0] }
    }
}
