package com.eignex.util.collections

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MutableIntDoubleMapTest {

    @Test
    fun `adding negative zero to a missing key starts from positive zero`() {
        val map = MutableIntDoubleMap()
        map.put(1, 0.0)
        val expected = map.addTo(1, -0.0)

        assertEquals(expected.toBits(), map.addTo(2, -0.0).toBits())
        assertEquals(expected.toBits(), map.getOrDefault(2, 1.0).toBits())
    }

    @Test
    fun `addTo should increment from zero and return the new value`() {
        val m = MutableIntDoubleMap()
        assertEquals(1.5, m.addTo(7, 1.5))
        assertEquals(4.0, m.addTo(7, 2.5))
        assertEquals(1, m.size)
        assertEquals(4.0, m.getOrDefault(7, 0.0))
    }

    @Test
    fun `remove should keep other entries findable across collisions`() {
        val m = MutableIntDoubleMap(4)
        for (k in 0 until 50) m.put(k, k.toDouble())
        for (k in 0 until 50 step 3) assertTrue(m.remove(k))
        for (k in 0 until 50) {
            if (k % 3 == 0) {
                assertFalse(m.containsKey(k), "removed key $k")
            } else {
                assertEquals(k.toDouble(), m.getOrDefault(k, -1.0), "survivor key $k")
            }
        }
        assertFalse(m.remove(0))
    }

    @Test
    fun `clear should empty the map and keep it reusable`() {
        val m = MutableIntDoubleMap()
        for (k in 0 until 30) m.put(k, k.toDouble())
        m.clear()
        assertEquals(0, m.size)
        m.put(99, 7.0)
        assertEquals(7.0, m.getOrDefault(99, -1.0))
        assertEquals(1, m.size)
    }

    @Test
    fun `clear to initial capacity should release a grown table`() {
        val m = MutableIntDoubleMap(4)
        val initialStorage = m.primitiveCapacityBytesInternal
        for (k in 0 until 30) m.put(k, k.toDouble())
        assertTrue(m.primitiveCapacityBytesInternal > initialStorage)

        m.clearToInitialCapacity()

        assertEquals(0, m.size)
        assertEquals(initialStorage, m.primitiveCapacityBytesInternal)
        assertFalse(m.containsKey(1))
        m.put(1, 7.0)
        assertEquals(7.0, m.getOrDefault(1, -1.0))
    }

    @Test
    fun `growth should preserve all entries`() {
        val m = MutableIntDoubleMap(8)
        for (k in 0 until 1000) m.put(k * 7, k.toDouble())
        assertEquals(1000, m.size)
        for (k in 0 until 1000) assertEquals(k.toDouble(), m.getOrDefault(k * 7, -1.0))
    }
}
