package com.eignex.util.io

import kotlin.test.Test
import kotlin.test.assertEquals

class CharSourceTest {
    @Test
    fun `readText should concatenate all chunks`() {
        assertEquals("abcdef", ChunkedCharSource(listOf("ab", "cd", "ef")).readText())
    }

    @Test
    fun `readText of an empty source should be empty`() {
        assertEquals("", StringCharSource("").readText())
    }

    @Test
    fun `lineSequence should split lines that straddle chunk boundaries`() {
        val src = ChunkedCharSource(listOf("one\ntw", "o\nthr", "ee"))
        assertEquals(listOf("one", "two", "three"), src.lineSequence().toList())
    }

    @Test
    fun `lineSequence should strip carriage returns including a split crlf`() {
        val src = ChunkedCharSource(listOf("a\r", "\nb\r\nc"))
        assertEquals(listOf("a", "b", "c"), src.lineSequence().toList())
    }

    @Test
    fun `lineSequence should yield a final unterminated line`() {
        assertEquals(listOf("x", "y"), StringCharSource("x\ny").lineSequence().toList())
    }

    @Test
    fun `lineSequence should keep blank lines`() {
        assertEquals(listOf("a", "", "b"), StringCharSource("a\n\nb").lineSequence().toList())
    }

    @Test
    fun `lineSequence should preserve a carriage return without a following newline`() {
        assertEquals(listOf("x\r"), StringCharSource("x\r").lineSequence().toList())
        assertEquals(listOf("\r"), StringCharSource("\r").lineSequence().toList())
        val source = ChunkedCharSource(listOf("a\r", "\nx", "\r"))
        assertEquals(listOf("a", "x\r"), source.lineSequence().toList())
    }

    @Test
    fun `forEachLine should split lines that straddle chunk boundaries`() {
        val src = ChunkedCharSource(listOf("one\ntw", "o\nthr", "ee"))
        assertEquals(listOf("one", "two", "three"), collectForEachLine(src))
    }

    @Test
    fun `forEachLine should strip carriage returns including a split crlf`() {
        val src = ChunkedCharSource(listOf("a\r", "\nb\r\nc"))
        assertEquals(listOf("a", "b", "c"), collectForEachLine(src))
    }

    @Test
    fun `forEachLine should keep blank lines and empty sources`() {
        assertEquals(emptyList(), collectForEachLine(StringCharSource("")))
        assertEquals(listOf("a", "", "b"), collectForEachLine(StringCharSource("a\n\nb")))
    }

    @Test
    fun `forEachLine should preserve a carriage return without a following newline`() {
        assertEquals(listOf("x\r"), collectForEachLine(StringCharSource("x\r")))
        assertEquals(listOf("\r"), collectForEachLine(StringCharSource("\r")))
        val source = ChunkedCharSource(listOf("a\r", "\nx", "\r"))
        assertEquals(listOf("a", "x\r"), collectForEachLine(source))
    }

    @Test
    fun `forEachLine should allow early non-local return`() {
        val seen = mutableListOf<String>()
        fun readFirstTwo(source: CharSource) {
            source.forEachLine { buf, start, end ->
                seen.add(buf.substring(start, end))
                if (seen.size == 2) return
            }
        }
        readFirstTwo(ChunkedCharSource(listOf("one\ntwo\n", "three\n")))
        assertEquals(listOf("one", "two"), seen)
    }

    private fun collectForEachLine(source: CharSource): List<String> {
        val out = mutableListOf<String>()
        source.forEachLine { buf, start, end -> out.add(buf.substring(start, end)) }
        return out
    }
}
