package com.eignex.util.collections

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PagedColumnTest {
    @Test
    fun `paged int column promotes to dense storage while preserving defaults and values`() {
        val column = PagedIntColumn(257, -1, ContiguousColumnPromotion(1_048_576) { true })
        column[0] = 2
        assertFalse(column.isDense)
        assertEquals(1024L, column.pageCapacityBytes(0))
        assertEquals(4L, column.unallocatedPageBytes(256))

        column[256] = 3

        assertTrue(column.isDense)
        assertEquals(listOf(2, -1, 3), listOf(column[0], column[255], column[256]))
        assertEquals(0L, column.unallocatedPageBytes(256))
    }

    @Test
    fun `paged int column releases pages returned to default and supports grow and materialize`() {
        val column = PagedIntColumn(257, default = -1)
        column[0] = 9
        column[0] = -1
        assertEquals(1024L, column.unallocatedPageBytes(0))

        column[256] = 5
        column.grow(520)
        assertEquals(520, column.size)
        assertEquals(5, column[256])
        assertEquals(-1, column[519])

        val dense = column.materialize()
        assertTrue(column.isDense)
        assertEquals(5, dense[256])
        assertEquals(-1, dense[519])
        assertFailsWith<IndexOutOfBoundsException> { column[520] }
    }

    @Test
    fun `paged byte column contiguous view sees later writes and respects promotion bounds`() {
        val column = PagedByteColumn(257, ContiguousColumnPromotion(1_048_576) { true })
        column[0] = 1
        column[256] = 2
        val view = assertNotNull(column.borrowContiguous())

        column[256] = 0

        assertEquals(0.toByte(), view[256])
    }

    @Test
    fun `paged byte column copies fully allocated pages only within maxSize`() {
        val column = PagedByteColumn(257)
        column[0] = 4
        assertNull(column.copyFullyAllocatedPages(300))

        column[256] = 7
        assertNull(column.copyFullyAllocatedPages(256))
        val copy = assertNotNull(column.copyFullyAllocatedPages(257))
        assertEquals(4.toByte(), copy[0])
        assertEquals(7.toByte(), copy[256])
        assertFailsWith<IndexOutOfBoundsException> { column[-1] }
        assertFailsWith<IndexOutOfBoundsException> { column[257] }
    }

    @Test
    fun `dense paged byte column grows while retaining entries`() {
        val backing = byteArrayOf(1, 2)
        val column = PagedByteColumn.dense(backing)
        column.grow(5)

        assertEquals(5, column.size)
        assertEquals(1.toByte(), column[0])
        assertEquals(2.toByte(), column[1])
        assertEquals(0.toByte(), column[4])
    }
}
