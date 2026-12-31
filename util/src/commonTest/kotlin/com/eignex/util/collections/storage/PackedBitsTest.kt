package com.eignex.util.collections.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PackedBitsTest {
    @Test
    fun `fillRange with callback visits each full interior word`() {
        val bits = LongArray(4)
        var interiorWords = 0

        PackedBits.fillRange(bits, 10, 200) { interiorWords++ }

        assertEquals(2, interiorWords)
        for (i in 0 until 256) {
            if (i in 10 until 200) assertTrue(PackedBits.has(bits, i)) else assertFalse(PackedBits.has(bits, i))
        }
    }

    @Test
    fun `fillRangeCount counts newly set bits across single and multiple words`() {
        val bits = LongArray(4)
        PackedBits.set(bits, 5)
        PackedBits.set(bits, 70)
        PackedBits.set(bits, 195)

        assertEquals(0, PackedBits.fillRangeCount(bits, 5, 5))
        assertEquals(4, PackedBits.fillRangeCount(bits, 3, 8))
        assertEquals(0, PackedBits.fillRangeCount(bits, 3, 8))

        var interiorWords = 0
        val added = PackedBits.fillRangeCount(bits, 60, 200) { interiorWords++ }

        assertEquals(2, interiorWords)
        assertEquals(138, added)
        assertEquals(145, PackedBits.popcount(bits))
    }

    @Test
    fun `fillRange rejects negative start on nonempty range`() {
        val bits = LongArray(2)
        assertFailsWith<IllegalArgumentException> { PackedBits.fillRange(bits, -1, 4) {} }
        assertFailsWith<IllegalArgumentException> { PackedBits.fillRangeCount(bits, -1, 4) }
    }
}
