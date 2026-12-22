package com.eignex.util.io

import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StandardInputTest {
    @Test
    fun `standard input yields available chunks without waiting for a newline or end of file`() {
        val previous = System.`in`
        val writer = PipedOutputStream()
        val reader = PipedInputStream(writer)
        try {
            System.setIn(reader)
            val source = openStandardInput()
            writer.write("(check-sat)".encodeToByteArray())
            writer.flush()

            assertEquals("(check-sat)", source.next())

            writer.write("(exit)".encodeToByteArray())
            writer.flush()
            assertEquals("(exit)", source.next())

            writer.close()
            assertNull(source.next())
        } finally {
            System.setIn(previous)
            writer.close()
            reader.close()
        }
    }

    @Test
    fun `standard input preserves multibyte characters split across writes`() {
        val previous = System.`in`
        val writer = PipedOutputStream()
        val reader = PipedInputStream(writer)
        val utf8 = "aé漢字🙂b".encodeToByteArray()
        try {
            System.setIn(reader)
            val source = openStandardInput()
            writer.write(utf8, 0, 2)
            writer.flush()
            assertEquals("a", source.next())

            writer.write(utf8, 2, 4)
            writer.flush()
            assertEquals("é漢", source.next())

            writer.write(utf8, 6, 5)
            writer.flush()
            assertEquals("字", source.next())

            writer.write(utf8, 11, utf8.size - 11)
            writer.flush()
            writer.close()
            assertEquals("🙂b", source.next())
            assertNull(source.next())
        } finally {
            System.setIn(previous)
            writer.close()
            reader.close()
        }
    }

    @Test
    fun `closing standard input stops future reads without closing the underlying stream`() {
        val previous = System.`in`
        val writer = PipedOutputStream()
        val reader = PipedInputStream(writer)
        try {
            System.setIn(reader)
            val source = openStandardInput()
            writer.write("first".encodeToByteArray())
            writer.flush()
            assertEquals("first", source.next())

            source.close()
            writer.write("second".encodeToByteArray())
            writer.flush()
            assertNull(source.next())

            val remaining = ByteArray(6)
            assertEquals(6, reader.read(remaining))
            assertEquals("second", remaining.decodeToString())
        } finally {
            System.setIn(previous)
            writer.close()
            reader.close()
        }
    }

    @Test
    fun `utf8 prefix boundary holds back only trailing incomplete sequences`() {
        val twoByte = "é".encodeToByteArray()
        val threeByte = "漢".encodeToByteArray()
        val fourByte = "🙂".encodeToByteArray()

        assertEquals(0, completeUtf8PrefixLength(ByteArray(0), 0))
        assertEquals(3, completeUtf8PrefixLength("abc".encodeToByteArray(), 3))
        assertEquals(0, completeUtf8PrefixLength(twoByte, 1))
        assertEquals(2, completeUtf8PrefixLength(twoByte, 2))
        assertEquals(0, completeUtf8PrefixLength(threeByte, 1))
        assertEquals(0, completeUtf8PrefixLength(threeByte, 2))
        assertEquals(3, completeUtf8PrefixLength(threeByte, 3))
        assertEquals(0, completeUtf8PrefixLength(fourByte, 1))
        assertEquals(0, completeUtf8PrefixLength(fourByte, 2))
        assertEquals(0, completeUtf8PrefixLength(fourByte, 3))
        assertEquals(4, completeUtf8PrefixLength(fourByte, 4))

        val prefixed = byteArrayOf('x'.code.toByte(), fourByte[0], fourByte[1])
        assertEquals(1, completeUtf8PrefixLength(prefixed, prefixed.size))

        val strayContinuation = byteArrayOf('x'.code.toByte(), 0x80.toByte())
        assertEquals(2, completeUtf8PrefixLength(strayContinuation, strayContinuation.size))

        val invalidLead = byteArrayOf('x'.code.toByte(), 0xC0.toByte())
        assertEquals(2, completeUtf8PrefixLength(invalidLead, invalidLead.size))
    }
}
