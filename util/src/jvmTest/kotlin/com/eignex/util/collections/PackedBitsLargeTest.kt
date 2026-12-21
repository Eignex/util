package com.eignex.util.collections

import com.eignex.util.collections.storage.PackedBits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PackedBitsLargeTest {
    @Test
    fun `packed results check the actual count and indices at the Int boundary`() {
        // Exercise the real 256 MiB boundary once, without making copies on smaller targets.
        val boundary = Int.MAX_VALUE / Long.SIZE_BITS + 1
        val words = LongArray(boundary + 1)
        words[boundary] = 1L
        assertEquals(1, PackedBits.popcount(words))
        assertFailsWith<ArithmeticException> { PackedBits.firstSet(words) }
        assertFailsWith<ArithmeticException> { PackedBits.lastSet(words) }
        words[boundary - 1] = Long.MIN_VALUE
        assertEquals(Int.MAX_VALUE, PackedBits.firstSet(words))
        words[boundary] = 0L
        assertEquals(Int.MAX_VALUE, PackedBits.lastSet(words))

        words.fill(-1L, 0, boundary)
        words[0] = -2L
        assertEquals(Int.MAX_VALUE, PackedBits.popcount(words))
        words[0] = -1L
        assertFailsWith<ArithmeticException> { PackedBits.popcount(words) }
    }
}
