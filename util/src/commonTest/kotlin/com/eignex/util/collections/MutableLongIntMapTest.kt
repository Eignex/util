package com.eignex.util.collections

import com.eignex.util.collections.cooperative.removeAndUpdate
import com.eignex.util.hash.fibonacciHash
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MutableLongIntMapTest {

    @Test
    fun `putIfAbsent distinguishes equal values and preserves every Int on a hit`() {
        val map = MutableLongIntMap()
        var insertions = 0
        for ((key, value) in listOf(Long.MIN_VALUE to Int.MIN_VALUE, 0L to 0, Long.MAX_VALUE to Int.MAX_VALUE)) {
            assertEquals(value, map.putIfAbsent(key, value) { insertions++ })
            assertEquals(value, map.putIfAbsent(key, value) { error("equal value counted as insertion") })
            assertEquals(value, map.putIfAbsent(key, value.inv()) { error("overwrote an existing value") })
            assertEquals(value, map.getOrDefault(key, value.inv()))
        }
        assertEquals(3, insertions)
        assertEquals(3, map.size)
    }

    @Test
    fun `putIfAbsent handles wrapped clusters backward shifts and growth before notifying`() {
        val keys = (0L..512L).filter { fibonacciHash(it) and 7 == 7 }.take(6)
        val map = MutableLongIntMap(4)
        repeat(4) { map.put(keys[it], it) }
        val original = map.keysInternal
        assertEquals(3, map.putIfAbsent(keys[3], 90) { error("duplicate") })
        assertTrue(original === map.keysInternal)
        assertTrue(map.remove(keys[0]))
        assertEquals(3, map.putIfAbsent(keys[3], 91) { error("shifted key lost") })
        var insertions = 0
        for (i in 4..5) {
            assertEquals(i, map.putIfAbsent(keys[i], i) {
                insertions++
                assertEquals(i, map.size)
                assertEquals(i, map.getOrDefault(keys[i], -1))
            })
        }
        assertEquals(2, insertions)
        assertTrue(original !== map.keysInternal)
        for (i in 1..5) assertEquals(i, map.getOrDefault(keys[i], -1))
        assertFalse(map.containsKey(keys[0]))
    }

    @Test
    fun `put should overwrite an existing key without growing size`() {
        val m = MutableLongIntMap()
        m.put(5L, 1)
        m.put(5L, 2)
        m.put(5L, 3)
        assertEquals(3, m.getOrDefault(5L, -1))
        assertEquals(1, m.size)
    }

    @Test
    fun `addTo should increment from zero and return the new value`() {
        val m = MutableLongIntMap()
        assertEquals(1, m.addTo(7_000_000_000L, 1))
        assertEquals(3, m.addTo(7_000_000_000L, 2))
        assertEquals(-1, m.addTo(7_000_000_000L, -4))
        assertEquals(-1, m.getOrDefault(7_000_000_000L, 0))
        assertEquals(1, m.size)
    }

    @Test
    fun `value equal to default should still be reported present`() {
        val m = MutableLongIntMap()
        m.put(5L, 0)
        assertEquals(0, m.getOrDefault(5L, 0))
        assertTrue(m.containsKey(5L))
    }

    @Test
    fun `remove should keep other entries findable across collisions`() {
        val m = MutableLongIntMap(4)
        for (k in 0L until 50L) m.put(k, (k * k).toInt())
        for (k in 0L until 50L step 3) assertTrue(m.remove(k))
        for (k in 0L until 50L) {
            if (k % 3 == 0L) {
                assertFalse(m.containsKey(k), "removed key $k")
                assertEquals(-1, m.getOrDefault(k, -1))
            } else {
                assertEquals((k * k).toInt(), m.getOrDefault(k, -1), "survivor key $k")
            }
        }
        assertFalse(m.remove(0L))
    }

    @Test
    fun `clear should empty the map and keep it reusable`() {
        val m = MutableLongIntMap()
        for (k in 0L until 30L) m.put(k, k.toInt())
        m.clear()
        assertEquals(0, m.size)
        assertFalse(m.containsKey(5L))
        m.put(99L, 7)
        assertEquals(7, m.getOrDefault(99L, -1))
        assertEquals(1, m.size)
    }

    @Test
    fun `forEach should visit every entry exactly once`() {
        val m = MutableLongIntMap()
        val expected = HashMap<Long, Int>()
        for (k in -10L..10L) {
            m.put(k, (k * 3).toInt())
            expected[k] = (k * 3).toInt()
        }
        val seen = HashMap<Long, Int>()
        m.forEach { key, value ->
            assertFalse(seen.containsKey(key), "duplicate visit of $key")
            seen[key] = value
        }
        assertEquals(expected, seen)
    }

    @Test
    fun `growth should preserve all entries`() {
        val m = MutableLongIntMap(8)
        for (k in 0L until 1000L) m.put(k * 7L, k.toInt())
        assertEquals(1000, m.size)
        for (k in 0L until 1000L) assertEquals(k.toInt(), m.getOrDefault(k * 7L, -1))
    }

    @Test
    fun `funded removal tracks a key shifted from slot zero to the last slot`() {
        val (first, second, third) = (0L..512L).filter { fibonacciHash(it) and 7 == 7 }.take(3)
        val map = MutableLongIntMap(4)
        map.put(first, 1)
        map.put(second, 2)
        map.put(third, 3)
        val charges = listOf(1L, 4L, 1L, 4L, 4L, 16L, 16L, 16L, 4L)
        for (stop in 0..charges.size) {
            var step = 0
            assertFailsWith<IllegalStateException> {
                map.removeAndUpdate(first, second, 42, {
                    assertEquals(charges[step], it)
                    if (step++ == stop) error("cancelled")
                }, {
                    assertEquals(charges.size, step)
                    step++
                    error("cancelled")
                })
            }
            assertEquals(stop + 1, step)
            assertEquals(3, map.size)
            assertEquals(1, map.getOrDefault(first, -1))
            assertEquals(2, map.getOrDefault(second, -1))
            assertEquals(3, map.getOrDefault(third, -1))
        }

        val paid = mutableListOf<Long>()
        assertTrue(map.removeAndUpdate(first, second, 42, { paid.add(it) }, { assertEquals(charges, paid) }))
        assertFalse(map.containsKey(first))
        assertEquals(42, map.getOrDefault(second, -1))
        assertEquals(3, map.getOrDefault(third, -1))
    }

    @Test
    fun `funded removal should preserve an updated mapping across collisions`() {
        for (removed in 0L until 50L) {
            val map = MutableLongIntMap(4)
            for (key in 0L until 50L) map.put(key, key.toInt())
            val updated = (removed + 1L) % 50L

            assertTrue(map.removeAndUpdate(removed, updated, 123, {}, {}))

            assertEquals(49, map.size)
            assertFalse(map.containsKey(removed))
            for (key in 0L until 50L) {
                if (key != removed) {
                    assertEquals(if (key == updated) 123 else key.toInt(), map.getOrDefault(key, -1))
                }
            }
        }
    }

    @Test
    fun `interrupted funded removal should preserve all mappings`() {
        for (stopAt in listOf(1L, 20L, 40L, Long.MAX_VALUE)) {
            val map = MutableLongIntMap(4)
            for (key in 0L until 50L) map.put(key, key.toInt())
            var work = 0L

            assertFailsWith<IllegalStateException> {
                map.removeAndUpdate(0L, 49L, 123, {
                    work += it
                    if (work >= stopAt) error("interrupted")
                }, { error("interrupted") })
            }

            assertEquals(50, map.size)
            for (key in 0L until 50L) assertEquals(key.toInt(), map.getOrDefault(key, -1))
        }
    }

    @Test
    fun `an absent update key should leave the removal uncommitted`() {
        val map = MutableLongIntMap()
        map.put(1L, 10)

        val committed = map.removeAndUpdate(1L, 2L, 20, {}, {})

        assertFalse(committed)
        assertEquals(1, map.size)
        assertEquals(10, map.getOrDefault(1L, -1))
    }
}
