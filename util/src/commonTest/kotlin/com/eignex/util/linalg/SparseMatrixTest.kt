package com.eignex.util.linalg

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SparseMatrixTest {
    @Test
    fun `ofColumns traverses sequential lists without indexed lookups`() {
        val entries = listOf(listOf(1 to 2.0), emptyList(), listOf(0 to 4.0))
        var lookups = 0
        val columns = object : List<List<Pair<Int, Double>>> by entries {
            override fun get(index: Int): List<Pair<Int, Double>> {
                lookups++
                return entries[index]
            }
        }
        val matrix = SparseMatrix.ofColumns(2, 3, columns)
        assertEquals(0, lookups)
        assertContentEquals(intArrayOf(0, 1, 1, 2), matrix.colPointers)
        assertContentEquals(doubleArrayOf(2.0, 4.0), matrix.values)
    }

    @Test
    fun `compaction preserves empty columns and stored zeros after earlier duplicates`() {
        val rows = intArrayOf(2, 2, 1, 0, 1, 1)
        val values = doubleArrayOf(3.0, -3.0, -1e16, -0.0, 1e16, 1.0)
        val expected = SparseMatrix.wrap(
            3, 3, intArrayOf(0, 1, 1, 3), intArrayOf(2, 0, 1), doubleArrayOf(0.0, -0.0, 1.0),
        )
        val entries = rows.indices.map { rows[it] to values[it] }
        assertEquals(expected, SparseMatrix.ofColumns(3, 3, listOf(entries.take(2), emptyList(), entries.drop(2))))
        assertEquals(expected, SparseMatrix.ofTriplets(3, 3, rows, intArrayOf(0, 0, 2, 2, 2, 2), values))
        assertEquals(expected, SparseMatrix.fromColumnEntries(3, 3, intArrayOf(0, 2, 2, 6), rows, values))
    }

    @Test
    fun `duplicate sums retain input order across column sizes and factories`() {
        for (count in listOf(24, 25, 65)) {
            val rows = IntArray(count) { if (it == 1 || it == 2 || it == 12) 0 else 1 }
            val values = DoubleArray(count)
            values[1] = -1e16
            values[2] = 1e16
            values[12] = 1.0
            val column = rows.indices.map { rows[it] to values[it] }
            val grouped = SparseMatrix.ofColumns(2, 2, listOf(column, column))
            assertEquals(1.0, grouped[0, 0])
            assertEquals(1.0, grouped[0, 1])
            val triplets = SparseMatrix.ofTriplets(2, 1, rows, IntArray(count), values)
            assertEquals(1.0, triplets[0, 0])
            val buckets = SparseMatrix.fromColumnEntries(2, 1, intArrayOf(0, count), rows, values)
            assertEquals(1.0, buckets[0, 0])
        }
    }

    @Test
    fun `compacting duplicate rows preserves column boundaries when index arrays are shared`() {
        val indices = intArrayOf(0, 4, 4, 5, 5, 5)
        val matrix = SparseMatrix.fromColumnEntries(6, 5, indices, indices, doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0))

        assertContentEquals(intArrayOf(0, 3, 3, 4, 4, 4), matrix.colPointers)
        assertContentEquals(intArrayOf(0, 4, 5, 5), matrix.rowIndices)
        assertContentEquals(doubleArrayOf(1.0, 5.0, 4.0, 5.0), matrix.values)
    }

    @Test
    fun `oversized sparse storage is rejected before allocation`() {
        val empty = SparseMatrix.ofColumns(Int.MAX_VALUE, 0, emptyList())
        assertFailsWith<IllegalArgumentException> { empty.transpose() }
        assertFailsWith<IllegalArgumentException> {
            SparseMatrix.ofTriplets(0, Int.MAX_VALUE, IntArray(0), IntArray(0), DoubleArray(0))
        }
        val column = object : AbstractList<Pair<Int, Double>>() {
            override val size = 1 shl 30
            override fun get(index: Int) = index to 1.0
        }
        assertFailsWith<IllegalArgumentException> {
            SparseMatrix.ofColumns(column.size, 2, listOf(column, column))
        }
    }

    @Test
    fun `sorting a column with repeatedly unbalanced partitions keeps rows paired with values`() {
        val count = 16_000
        val rows = IntArray(count) { it }
        // Undo each partition swap in reverse order so the middle pivot is always the smallest row.
        for (lo in rows.lastIndex downTo 0) {
            val mid = (lo + rows.lastIndex) / 2
            val tmp = rows[mid]
            rows[mid] = rows[lo]
            rows[lo] = tmp
        }
        val values = DoubleArray(count) { rows[it] + 0.25 }
        val matrix = SparseMatrix.fromColumnEntries(count, 1, intArrayOf(0, count), rows, values)

        assertContentEquals(IntArray(count) { it }, matrix.rowIndices)
        assertContentEquals(DoubleArray(count) { it + 0.25 }, matrix.values)
    }

    @Test
    fun `intermediate column pointers cannot extend past the final pointer`() {
        val pointers = intArrayOf(0, 2, 1)
        val rows = intArrayOf(0)
        val values = doubleArrayOf(1.0)
        assertFailsWith<IllegalArgumentException> { SparseMatrix.wrap(2, 2, pointers, rows, values) }
        assertFailsWith<IllegalArgumentException> { SparseMatrix.fromColumnEntries(2, 2, pointers, rows, values) }
    }

    @Test
    fun `storage accessors reject the column sentinel and unused entries`() {
        val m = SparseMatrix.wrap(2, 1, intArrayOf(0, 1), intArrayOf(1, 99), doubleArrayOf(5.0))
        assertFailsWith<IndexOutOfBoundsException> { m.columnStart(1) }
        assertFailsWith<IndexOutOfBoundsException> { m.columnEnd(-1) }
        assertFailsWith<IndexOutOfBoundsException> { m.rowIndexAt(1) }
    }

    @Test
    fun `column writes read original coefficients when the destination shares storage`() {
        val data = doubleArrayOf(1.0, 2.0, 3.0, 4.0)
        val m = SparseMatrix.wrap(4, 2, intArrayOf(0, 1, 3), intArrayOf(0, 2, 3), data)
        m.scatterColumn(1, data)
        assertContentEquals(doubleArrayOf(1.0, 2.0, 2.0, 3.0), data)
        m.axpyColumn(2.0, 1, data)
        assertContentEquals(doubleArrayOf(1.0, 2.0, 6.0, 7.0), data)
    }

    @Test
    fun `wrap rejects nonmonotonic pointers and unsorted or out of range rows`() {
        assertFailsWith<IllegalArgumentException> {
            SparseMatrix.wrap(2, 1, intArrayOf(1, 1), IntArray(1), DoubleArray(1))
        }
        assertFailsWith<IllegalArgumentException> {
            SparseMatrix.wrap(2, 1, intArrayOf(0, 2), intArrayOf(1, 0), doubleArrayOf(1.0, 2.0))
        }
        assertFailsWith<IllegalArgumentException> {
            SparseMatrix.wrap(2, 1, intArrayOf(0, 2), intArrayOf(0, 0), doubleArrayOf(1.0, 2.0))
        }
        assertFailsWith<IllegalArgumentException> {
            SparseMatrix.wrap(2, 1, intArrayOf(0, 1), intArrayOf(2), doubleArrayOf(1.0))
        }
    }

    @Test
    fun `ofTriplets preserves ordered entries across interleaved columns and gaps`() {
        val matrix = SparseMatrix.ofTriplets(
            rows = 4,
            cols = 5,
            rowIndices = intArrayOf(1, 0, 3, 2),
            colIndices = intArrayOf(3, 1, 3, 1),
            values = doubleArrayOf(5.0, -0.0, 7.0, 2.0),
        )

        assertContentEquals(intArrayOf(0, 0, 2, 2, 4, 4), matrix.colPointers)
        assertContentEquals(intArrayOf(0, 2, 1, 3), matrix.rowIndices)
        assertContentEquals(doubleArrayOf(-0.0, 2.0, 5.0, 7.0), matrix.values)
    }

    @Test
    fun `ofTriplets combines equal rows in otherwise ordered interleaved columns`() {
        val matrix = SparseMatrix.ofTriplets(
            rows = 3,
            cols = 2,
            rowIndices = intArrayOf(0, 1, 2, 2, 2),
            colIndices = intArrayOf(0, 1, 0, 1, 0),
            values = doubleArrayOf(1.0, 2.0, 3.0, 4.0, -3.0),
        )

        assertContentEquals(intArrayOf(0, 2, 4), matrix.colPointers)
        assertContentEquals(intArrayOf(0, 2, 1, 2), matrix.rowIndices)
        assertContentEquals(doubleArrayOf(1.0, 0.0, 2.0, 4.0), matrix.values)
    }

    @Test
    fun `ofTriplets sorts within columns and sums duplicate coordinates`() {
        val matrix = SparseMatrix.ofTriplets(
            rows = 3,
            cols = 2,
            rowIndices = intArrayOf(2, 0, 2, 1),
            colIndices = intArrayOf(0, 0, 0, 1),
            values = doubleArrayOf(3.0, 1.0, 4.0, -2.0),
        )

        assertEquals(3, matrix.nnz)
        assertEquals(1.0, matrix[0, 0])
        assertEquals(0.0, matrix[1, 0])
        assertEquals(7.0, matrix[2, 0])
        assertEquals(-2.0, matrix[1, 1])
    }

    @Test
    fun `transpose preserves empty columns and stored zeros and ignores spare capacity`() {
        val matrix = SparseMatrix.wrap(
            rows = 5,
            cols = 3,
            colPointers = intArrayOf(0, 2, 2, 3),
            rowIndices = intArrayOf(1, 3, 1, 99),
            values = doubleArrayOf(-0.0, 4.0, 5.0, 99.0),
        )

        val transposed = matrix.transpose()

        assertContentEquals(intArrayOf(0, 0, 2, 2, 3, 3), transposed.colPointers)
        assertContentEquals(intArrayOf(0, 2, 0), transposed.rowIndices)
        assertContentEquals(doubleArrayOf(-0.0, 5.0, 4.0), transposed.values)
        assertEquals(matrix, transposed.transpose())
    }

    @Test
    fun `transpose retains the opposite dimension when one dimension is zero`() {
        val matrix = SparseMatrix.ofTriplets(0, 3, IntArray(0), IntArray(0), DoubleArray(0))

        val transposed = matrix.transpose()

        assertEquals(3, transposed.rows)
        assertEquals(0, transposed.cols)
        assertContentEquals(intArrayOf(0), transposed.colPointers)
        assertEquals(matrix, transposed.transpose())
    }

    @Test
    fun `transpose preserves sorted column structure and entries`() {
        val matrix = SparseMatrix.ofColumns(
            rows = 3,
            cols = 2,
            columns = listOf(listOf(2 to 5.0, 0 to 1.0), listOf(1 to -3.0, 0 to 2.0)),
        )

        val transposed = matrix.transpose()

        assertEquals(2, transposed.rows)
        assertEquals(3, transposed.cols)
        assertEquals(1.0, transposed[0, 0])
        assertEquals(2.0, transposed[1, 0])
        assertEquals(-3.0, transposed[1, 1])
        assertEquals(5.0, transposed[0, 2])
        assertEquals(0.0, transposed[0, 1])
    }

    @Test
    fun `column arithmetic helpers dot axpy and scatter match stored entries`() {
        val matrix = SparseMatrix.ofColumns(
            rows = 4,
            cols = 2,
            columns = listOf(listOf(1 to 2.0, 3 to -4.0), listOf(0 to 5.0, 2 to 1.5)),
        )
        val dense = doubleArrayOf(10.0, 3.0, 2.0, -1.0)
        val axpyTarget = doubleArrayOf(1.0, 2.0, 3.0, 4.0)
        val scatterTarget = DoubleArray(4)

        val dot = matrix.dotColumn(0, dense)
        matrix.axpyColumn(2.0, 1, axpyTarget)
        matrix.scatterColumn(0, scatterTarget)

        assertEquals(10.0, dot)
        assertContentEquals(doubleArrayOf(11.0, 2.0, 6.0, 4.0), axpyTarget)
        assertContentEquals(doubleArrayOf(0.0, 2.0, 0.0, -4.0), scatterTarget)
    }

    @Test
    fun `fromColumnEntries canonicalizes unsorted and duplicate column entries`() {
        val matrix = SparseMatrix.fromColumnEntries(
            rows = 3,
            cols = 2,
            colPointers = intArrayOf(0, 3, 5),
            rowIndices = intArrayOf(2, 0, 2, 1, 0),
            values = doubleArrayOf(3.0, 1.0, 4.0, -2.0, 5.0),
        )

        assertEquals(4, matrix.nnz)
        assertEquals(1.0, matrix[0, 0])
        assertEquals(7.0, matrix[2, 0])
        assertEquals(5.0, matrix[0, 1])
        assertEquals(-2.0, matrix[1, 1])
    }

    @Test
    fun `copy trims trailing capacity and detaches backing arrays`() {
        val rowIndices = intArrayOf(0, 2, 99, 99)
        val values = doubleArrayOf(1.0, 3.0, 99.0, 99.0)
        val matrix = SparseMatrix.wrap(3, 1, intArrayOf(0, 2), rowIndices, values)
        val copied = matrix.copy()
        values[0] = -5.0

        assertEquals(2, copied.rowIndices.size)
        assertEquals(2, copied.values.size)
        assertEquals(1.0, copied[0, 0])
        assertEquals(3.0, copied[2, 0])
    }

    @Test
    fun `dotColumnWithMagnitude returns both signed dot product and absolute term sum`() {
        val matrix = SparseMatrix.ofColumns(
            rows = 4,
            cols = 2,
            columns = listOf(listOf(0 to 3.0, 2 to -3.0, 3 to 1.5), emptyList()),
        )
        val dense = doubleArrayOf(2.0, 9.0, 2.0, -4.0)
        var dot = Double.NaN
        var magnitude = Double.NaN

        matrix.dotColumnWithMagnitude(0, dense) { d, m ->
            dot = d
            magnitude = m
        }

        assertEquals(-6.0, dot)
        assertEquals(18.0, magnitude)

        matrix.dotColumnWithMagnitude(1, dense) { d, m ->
            dot = d
            magnitude = m
        }
        assertEquals(0.0, dot)
        assertEquals(0.0, magnitude)
    }

    @Test
    fun `axpyColumnWithMagnitude accumulates signed and absolute updates and handles aliasing`() {
        val matrix = SparseMatrix.ofColumns(
            rows = 4,
            cols = 2,
            columns = listOf(listOf(1 to 2.0, 3 to -4.0), listOf(0 to 5.0, 2 to -1.5)),
        )
        val destination = doubleArrayOf(1.0, 2.0, 3.0, 4.0)
        val magnitude = doubleArrayOf(1.0, 2.0, 3.0, 4.0)

        matrix.axpyColumnWithMagnitude(-2.0, 1, destination, magnitude)
        matrix.axpyColumnWithMagnitude(0.0, 0, destination, magnitude)

        assertContentEquals(doubleArrayOf(-9.0, 2.0, 6.0, 4.0), destination)
        assertContentEquals(doubleArrayOf(11.0, 2.0, 6.0, 4.0), magnitude)

        val shared = doubleArrayOf(1.0, 2.0, -3.0, 4.0)
        val aliased = SparseMatrix.wrap(4, 2, intArrayOf(0, 1, 3), intArrayOf(0, 2, 3), shared)
        val aliasedMag = DoubleArray(4)
        aliased.axpyColumnWithMagnitude(2.0, 1, shared, aliasedMag)

        assertContentEquals(doubleArrayOf(1.0, 2.0, 1.0, -2.0), shared)
        assertContentEquals(doubleArrayOf(0.0, 0.0, 4.0, 6.0), aliasedMag)

        val sharedMag = doubleArrayOf(1.0, 2.0, -3.0, 4.0)
        val aliasedForMag = SparseMatrix.wrap(4, 2, intArrayOf(0, 1, 3), intArrayOf(0, 2, 3), sharedMag)
        val aliasedDest = DoubleArray(4)
        aliasedForMag.axpyColumnWithMagnitude(-2.0, 1, aliasedDest, sharedMag)

        assertContentEquals(doubleArrayOf(0.0, 0.0, -4.0, 6.0), aliasedDest)
        assertContentEquals(doubleArrayOf(1.0, 2.0, 1.0, 10.0), sharedMag)
    }
}
