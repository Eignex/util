package com.eignex.util.collections

import com.eignex.util.collections.internals.checkTableInsertion
import com.eignex.util.collections.internals.grownListCapacity
import com.eignex.util.collections.storage.hashTableCapacity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CollectionExtrasTest {
    @Test
    fun `list capacity growth respects minimums and limits without wrapping`() {
        val large = 1 shl 30
        assertTrue(grownListCapacity(large, large + 1L) > large)
        assertEquals(17, grownListCapacity(16, 17L, 17))
        assertEquals(100, grownListCapacity(8, 100L))
        assertFailsWith<IllegalStateException> { grownListCapacity(large, Int.MAX_VALUE + 1L) }
    }

    @Test
    fun `inserting past the final half-full table is rejected before doubling overflows`() {
        val limit = 1 shl 29
        checkTableInsertion(limit - 1)
        assertFailsWith<IllegalStateException> { checkTableInsertion(limit) }
    }

    @Test
    fun `hash collection constructors reject unsupported capacities`() {
        val constructors: List<(Int) -> Any> = listOf(
            { IntHashSet(it) },
            { LongHashSet(it) },
            { MutableIntIntMap(it) },
            { MutableIntLongMap(it) },
            { MutableIntDoubleMap(it) },
            { MutableIntObjectMap<String>(it) },
            { MutableLongIntMap(it) },
            { MutableLongObjectMap<String>(it) },
        )
        for (capacity in listOf(Int.MIN_VALUE, -1, (1 shl 29) + 1, 1 shl 30, Int.MAX_VALUE)) {
            for (construct in constructors) {
                assertFailsWith<IllegalArgumentException>("capacity=$capacity") { construct(capacity) }
            }
        }
    }

    @Test
    fun `table sizing provides half load capacity without overflow`() {
        for ((entries, capacity) in listOf(0 to 8, 4 to 8, 5 to 16, 1000 to 2048, (1 shl 29) to (1 shl 30))) {
            assertEquals(capacity, hashTableCapacity(entries))
        }
        assertFailsWith<IllegalArgumentException> { hashTableCapacity(-1) }
        assertFailsWith<IllegalArgumentException> { hashTableCapacity((1 shl 29) + 1) }
    }
}
