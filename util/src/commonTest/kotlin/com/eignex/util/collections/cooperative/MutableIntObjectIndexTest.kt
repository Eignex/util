package com.eignex.util.collections.cooperative

import com.eignex.util.collections.storage.primitiveCapacityBytes
import com.eignex.util.collections.storage.referenceCapacity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MutableIntObjectIndexTest {
    @Test
    fun `overwriting extreme keys retains independent values`() {
        val index = MutableIntObjectIndex<String>()
        index.put(0, "zero")
        index.put(Int.MAX_VALUE, "last")
        index.put(16, "middle")

        index.put(0, "updated")

        assertEquals(3, index.size)
        assertEquals("updated", index[0])
        assertEquals("middle", index[16])
        assertEquals("last", index[Int.MAX_VALUE])
        assertNull(index[15])
        assertNull(index[-1])
    }

    @Test
    fun `ordered lookup crosses sparse prefixes and handles boundary targets`() {
        val index = MutableIntObjectIndex<String>()
        val keys = listOf(0, 2, 4, 8, 16, 1 shl 30, Int.MAX_VALUE)
        for (key in keys.reversed()) index.put(key, key.toString())

        for (from in listOf(-5L, 0L, 1L, 3L, 6L, 17L, (1 shl 30).toLong(), Int.MAX_VALUE.toLong() + 1L)) {
            val next = index.firstAtOrAfter(from) {}
            assertEquals(keys.firstOrNull { it.toLong() >= from }, next?.key)
        }
    }

    @Test
    fun `deleting sparse rows restores capacity beside surviving extreme keys`() {
        val index = MutableIntObjectIndex<String>()
        index.put(0, "first")
        index.put(Int.MAX_VALUE, "last")
        val bytes = index.primitiveCapacityBytes
        val references = index.referenceCapacity
        for (key in 1..20_000) index.put(key, key.toString())

        for (key in 1..20_000) {
            val slot = assertNotNull(index.firstAtOrAfter(key.toLong()) {})
            assertEquals(key, slot.key)
            assertTrue(index.remove(slot, {}, {}))
        }

        assertEquals(bytes, index.primitiveCapacityBytes)
        assertEquals(references, index.referenceCapacity)
        assertEquals(2, index.size)
        assertEquals("first", index[0])
        assertEquals("last", index[Int.MAX_VALUE])
    }

    @Test
    fun `cancellation after funding preserves both entries and their capacity`() {
        val index = MutableIntObjectIndex<String>()
        index.put(0, "first")
        index.put(Int.MAX_VALUE, "last")
        val slot = assertNotNull(index.firstAtOrAfter(0L) {})
        val bytes = index.primitiveCapacityBytes
        val references = index.referenceCapacity
        var funded = 0L

        assertFailsWith<IllegalStateException> {
            index.remove(slot, { funded += it }, { error("cancelled") })
        }

        assertTrue(funded > 0L)
        assertEquals(2, index.size)
        assertEquals(bytes, index.primitiveCapacityBytes)
        assertEquals(references, index.referenceCapacity)
        assertEquals("first", index[0])
        assertEquals("last", index[Int.MAX_VALUE])
    }

    @Test
    fun `retired and foreign slots do not remove a replacement entry`() {
        val index = MutableIntObjectIndex<String>()
        index.put(7, "old")
        val old = assertNotNull(index.firstAtOrAfter(7L) {})
        assertTrue(index.remove(old, {}, {}))
        index.put(7, "new")
        val foreign = MutableIntObjectIndex<String>()
        foreign.put(7, "foreign")
        val other = assertNotNull(foreign.firstAtOrAfter(7L) {})

        assertFalse(index.remove(old, {}, {}))
        assertFalse(index.remove(other, {}, {}))

        assertEquals("new", index[7])
        assertEquals("foreign", foreign[7])
    }

    @Test
    fun `lookup funds each visited node before exposing its value`() {
        val index = MutableIntObjectIndex<String>()
        for (key in 0..63) index.put(key, key.toString())
        var visits = 0L

        assertFailsWith<IllegalStateException> {
            index.lookup(63) { if (visits >= 2L) error("cancelled") else visits += it }
        }

        assertEquals("63", index[63])
        assertEquals(64, index.size)
    }

    @Test
    fun `insertionWork bounds actual put work even when inserting a small key into a deep trie`() {
        val index = MutableIntObjectIndex<String>()
        for (bit in 0..30) {
            val key = 1 shl bit
            val bound = index.insertionWork(key)
            val actual = index.put(key, key.toString())
            assertTrue(actual <= bound, "key=$key actual=$actual exceeded bound=$bound")
        }
        for (key in listOf(0, 1, 3, Int.MAX_VALUE)) {
            val bound = index.insertionWork(key)
            val actual = index.put(key, key.toString())
            assertTrue(actual <= bound, "key=$key actual=$actual exceeded bound=$bound")
        }
    }
}
