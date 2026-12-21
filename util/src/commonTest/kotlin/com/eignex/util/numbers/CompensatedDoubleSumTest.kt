package com.eignex.util.numbers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CompensatedDoubleSumTest {

    @Test
    fun `preserves small terms across large cancelling updates`() {
        val sum = CompensatedDoubleSum()
        assertTrue(sum.add(1e16))
        assertTrue(sum.add(1.0))
        assertTrue(sum.subtract(1e16))

        assertFalse(sum.overflowed)
        assertEquals(1.0, sum.value())
        assertEquals(0.0, sum.residual(1.0))
        assertEquals(0.0, sum.negatedResidual(1.0))
    }

    @Test
    fun `residual retains low-order precision near a large bound`() {
        val sum = CompensatedDoubleSum()
        sum.add(1e16)
        sum.add(0.25)

        assertEquals(0.25, sum.residual(1e16))
        assertEquals(-0.25, sum.negatedResidual(1e16))
    }

    @Test
    fun `non-finite inputs and intermediate overflow latch overflowed until cleared`() {
        val sum = CompensatedDoubleSum()
        assertTrue(sum.add(Double.MAX_VALUE))
        assertFalse(sum.add(Double.MAX_VALUE))
        assertTrue(sum.overflowed)
        assertTrue(sum.value().isNaN())
        assertTrue(sum.residual(0.0).isNaN())
        assertTrue(sum.negatedResidual(0.0).isNaN())

        // Stays latched on finite updates until reset.
        assertFalse(sum.add(1.0))
        assertTrue(sum.overflowed)

        sum.clear()
        assertFalse(sum.overflowed)
        assertEquals(0.0, sum.value())

        // Accumulated compensation pushing Double.MAX_VALUE past finite range also latches.
        sum.set(Double.MAX_VALUE)
        assertTrue(sum.add(5e291))
        assertFalse(sum.add(6e291))
        assertTrue(sum.overflowed)
        assertTrue(sum.value().isNaN())
    }

    @Test
    fun `set and copyFrom transfer components and overflow state`() {
        val src = CompensatedDoubleSum()
        src.add(1e16)
        src.add(0.5)

        val dst = CompensatedDoubleSum()
        dst.copyFrom(src)
        assertEquals(src.hi, dst.hi)
        assertEquals(src.lo, dst.lo)
        assertEquals(0.5, dst.residual(1e16))

        dst.set(Double.POSITIVE_INFINITY)
        assertTrue(dst.overflowed)
        assertTrue(dst.value().isNaN())

        dst.set(3.5)
        assertFalse(dst.overflowed)
        assertEquals(3.5, dst.value())
    }
}
