package com.eignex.util.collections

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BlockedIntSpanMapTest {
    @Test
    fun `contiguous spans across block boundaries and dense single-key spills resolve exact values`() {
        val map = BlockedIntSpanMap()
        map.putRange(19, 64, 0)
        map.putRange(83, 32, 1)
        map.put(115, 2)
        map.put(116, 3)
        map.put(117, 4)
        map.putRange(118, 64, 5)

        assertEquals(-1, map[-1])
        assertEquals(-1, map[0])
        assertEquals(-1, map[18])
        assertEquals(-1, map[182])
        assertFalse(map.hasOverwrites)
        for (k in 19 until 83) assertEquals(0, map[k])
        for (k in 83 until 115) assertEquals(1, map[k])
        assertEquals(2, map[115])
        assertEquals(3, map[116])
        assertEquals(4, map[117])
        for (k in 118 until 182) assertEquals(5, map[k])
    }

    @Test
    fun `sparse gaps and out-of-order block prepends keep prior mappings and empty gaps intact`() {
        val map = BlockedIntSpanMap()
        map.putRange(1_000_000, 64, 0)
        map.putRange(100, 32, 1)
        map.putRange(500_010, 16, 2)

        assertEquals(-1, map[99])
        assertEquals(-1, map[132])
        assertEquals(-1, map[500_009])
        assertEquals(-1, map[500_026])
        assertEquals(-1, map[999_999])
        assertEquals(-1, map[1_000_064])
        for (k in 1_000_000 until 1_000_064) assertEquals(0, map[k])
        for (k in 100 until 132) assertEquals(1, map[k])
        for (k in 500_010 until 500_026) assertEquals(2, map[k])
    }

    @Test
    fun `reserveRange and scattered puts preserve unmapped gaps`() {
        val map = BlockedIntSpanMap()
        val keys = intArrayOf(4_000, 12, 10_005, 300, 4_003)
        map.reserveRange(12, 10_005)
        for (key in keys) map.put(key, 7)

        for (key in keys) assertEquals(7, map[key])
        assertEquals(-1, map[301])
        assertEquals(-1, map[4_001])
        assertEquals(-1, map[4_002])
        assertFalse(map.hasOverwrites)
    }

    @Test
    fun `overwriting a key updates only that key and sets hasOverwrites`() {
        val map = BlockedIntSpanMap()
        map.putRange(64, 8, 0)
        assertFalse(map.hasOverwrites)
        // Re-writing the same value does not count as an overwrite.
        map.put(66, 0)
        assertFalse(map.hasOverwrites)

        map.put(66, 1)
        map.put(70, 1)
        assertTrue(map.hasOverwrites)

        assertEquals(0, map[65])
        assertEquals(1, map[66])
        assertEquals(0, map[67])
        assertEquals(1, map[70])
        assertEquals(0, map[71])
    }

    @Test
    fun `large values up to Int MAX_VALUE spill cleanly without overflow`() {
        val map = BlockedIntSpanMap()
        map.putRange(0, 4, 1)
        map.put(2, Int.MAX_VALUE)

        assertTrue(map.hasOverwrites)
        assertEquals(1, map[0])
        assertEquals(1, map[1])
        assertEquals(Int.MAX_VALUE, map[2])
        assertEquals(1, map[3])
        assertEquals(-1, map[4])
    }

    @Test
    fun `negative keys values or overflowing ranges are rejected`() {
        val map = BlockedIntSpanMap()
        assertFailsWith<IllegalArgumentException> { map.put(-1, 0) }
        assertFailsWith<IllegalArgumentException> { map.put(0, -1) }
        assertFailsWith<IllegalArgumentException> { map.putRange(Int.MAX_VALUE, 2, 0) }
        assertFailsWith<IllegalArgumentException> { map.reserveRange(5, 4) }
    }
}
