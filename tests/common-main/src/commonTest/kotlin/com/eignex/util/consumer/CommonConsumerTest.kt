package com.eignex.util.consumer

import com.eignex.util.collections.MutableLongIntMap
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CommonConsumerTest {
    @Test
    fun `storage and cooperative extensions are usable across modules`() {
        val consumer = CommonConsumer()
        assertEquals(42, consumer.firstStoredKey())
        assertEquals(44L, consumer.inspectStorage())
    }

    @Test
    fun `single probe insertion can return early after committing across modules`() {
        val consumer = CommonConsumer()
        val map = MutableLongIntMap()
        assertEquals(-1, consumer.insertSignature(map, 42L, 7))
        assertEquals(7, consumer.insertSignature(map, 42L, 7))
        assertEquals(7, consumer.insertSignature(map, 42L, 8))
    }

    @Test
    fun `fixed and dynamic bitsets share contracts across modules`() {
        assertContentEquals(BooleanArray(130) { it == 129 }, CommonConsumer().dynamicHeader())
    }

    @Test
    fun `dynamic traversal can inline a nonlocal return across modules`() {
        assertEquals(64, CommonConsumer().firstDynamicFlag())
    }

    @Test
    fun `specialized primitive containers work across modules`() {
        assertEquals(22, CommonConsumer().exerciseSpecializedContainers())
    }

    @Test
    fun `generic graph hashing linalg and sorting algorithms work across modules`() {
        assertEquals(20, CommonConsumer().exerciseGenericAlgorithms())
    }

    @Test
    fun `collection defaults work for implementations in consuming modules`() {
        assertContentEquals(intArrayOf(1, 3, 3), CommonConsumer().sortedElements())
    }

    @Test
    fun `mutable and immutable maps share lookup contracts across modules`() {
        assertEquals(listOf(42, 42), CommonConsumer().lookupDefaults())
    }

    @Test
    fun `checked arithmetic can return early or supply a fallback across modules`() {
        val consumer = CommonConsumer()
        assertEquals(15L, consumer.checkedExpression(4, 1))
        assertEquals(11L, consumer.checkedExpression(Long.MAX_VALUE, 1))
        assertEquals(12L, consumer.checkedExpression(Long.MIN_VALUE, 1))
        assertEquals(13L, consumer.checkedExpression(Long.MAX_VALUE, 0))
    }

    @Test
    fun `combined division returns the callback result outside its defining module`() {
        assertEquals(-3L to -1L, CommonConsumer().divideWithRemainder(-7, 2))
    }

    @Test
    fun `big integer remainder retains the dividend sign outside its defining module`() {
        val consumer = CommonConsumer()

        assertEquals(-1L, consumer.normalizedRemainder(-7, 2))
        assertEquals(1L, consumer.normalizedRemainder(7, -2))
        assertEquals(-1L, consumer.normalizedRemainder(-7, -2))
    }

    @Test
    fun `big integer shifts and arithmetic retain their common contracts`() {
        val consumer = CommonConsumer()

        assertEquals("-2", consumer.shiftedNegative())
        assertTrue(consumer.arbitraryPrecisionIdentity())
    }

    @Test
    fun `common storage can combine locks additive counters and reference election`() {
        val consumer = CommonConsumer()

        assertEquals(3L, consumer.update(3L))
        assertEquals(7L, consumer.update(4L))
        assertTrue(consumer.elect(Any()))
        assertFalse(consumer.elect(Any()))
    }

    @Test
    fun `parallel tasks are callable from a common consumer`() {
        assertEquals(listOf(7, 11), CommonConsumer().taskResults())
    }

    @Test
    fun `identity hashing is callable from a common consumer`() {
        val consumer = CommonConsumer()
        val value = Any()

        assertEquals(consumer.hash(value), consumer.hash(value))
    }

    @Test
    fun `file input is usable without a platform source set`() {
        assertEquals("é漢字🙂\nshared input\n", CommonConsumer().readFixture())
    }

    @Test
    fun `compressed file input handles quoted paths from common code`() {
        assertEquals("é漢字🙂\nshared input\n", CommonConsumer().readFixture(compressed = true))
    }

    @Test
    fun `text scanners are usable from common code`() {
        assertEquals('é'.code, CommonConsumer().parseFirst("é漢字🙂"))
    }
}
