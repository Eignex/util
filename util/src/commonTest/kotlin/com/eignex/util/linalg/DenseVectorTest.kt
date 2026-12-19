package com.eignex.util.linalg

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class DenseVectorTest {
    @Test
    fun `of copies input and zero allocates zeroed storage`() {
        val raw = doubleArrayOf(1.0, 2.0, 3.0)
        val copied = DenseVector.of(raw)
        raw[0] = 99.0

        assertEquals(1.0, copied[0])
        assertContentEquals(doubleArrayOf(1.0, 2.0, 3.0), copied.toDoubleArray())
        assertContentEquals(doubleArrayOf(0.0, 0.0), DenseVector.zero(2).toDoubleArray())
    }

    @Test
    fun `wrap and view share backing storage across positive and negative strides`() {
        val backing = doubleArrayOf(10.0, 20.0, 30.0, 40.0, 50.0)
        val strided = DenseVector.wrap(backing, offset = 1, size = 2, stride = 2)
        val reversed = DenseVector.wrap(backing, offset = 4, size = 3, stride = -2)

        strided[1] = 45.0

        assertContentEquals(doubleArrayOf(20.0, 45.0), strided.toDoubleArray())
        assertContentEquals(doubleArrayOf(50.0, 30.0, 10.0), reversed.toDoubleArray())
        assertContentEquals(doubleArrayOf(30.0, 50.0), reversed.view(1, 2, -1).toDoubleArray())
    }

    @Test
    fun `forEachStored and copy preserve logical entries`() {
        val backing = doubleArrayOf(1.0, 2.0, 3.0, 4.0)
        val view = DenseVector.wrap(backing, offset = 1, size = 2, stride = 2)
        val visited = mutableListOf<Pair<Int, Double>>()

        view.forEachStored { i, v -> visited += i to v }
        val copied = view.copy()
        backing[1] = -9.0

        assertEquals(listOf(0 to 2.0, 1 to 4.0), visited)
        assertEquals(DenseVector.of(doubleArrayOf(2.0, 4.0)), copied)
        assertNotEquals(view, copied)
    }

    @Test
    fun `bounds and view validation reject invalid shapes and indices`() {
        assertFailsWith<IllegalArgumentException> { DenseVector.zero(-1) }
        assertFailsWith<IllegalArgumentException> { DenseVector.wrap(DoubleArray(3), offset = 0, size = 2, stride = 0) }
        assertFailsWith<IllegalArgumentException> { DenseVector.wrap(DoubleArray(3), offset = 2, size = 2, stride = 1) }
        assertFailsWith<IndexOutOfBoundsException> { DenseVector.zero(2)[2] }
        assertFailsWith<IndexOutOfBoundsException> { DenseVector.zero(2)[-1] = 1.0 }
    }
}
