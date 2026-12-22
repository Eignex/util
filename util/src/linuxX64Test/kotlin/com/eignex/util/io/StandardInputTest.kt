@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.eignex.util.io

import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.usePinned
import platform.posix.close
import platform.posix.pipe
import platform.posix.write
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class StandardInputTest {
    @Test
    fun yieldsAvailablePipeChunksWithoutWaitingForNewlineOrEof() = withPipe { readFd, writeFd, closeWrite ->
        val source = PosixFdCharSource(readFd)
        writeAll(writeFd, "(check-sat)".encodeToByteArray())

        assertEquals("(check-sat)", source.next())

        writeAll(writeFd, "(exit)".encodeToByteArray())
        assertEquals("(exit)", source.next())

        closeWrite()
        assertNull(source.next())
    }

    @Test
    fun preservesMultibyteUtf8AcrossPipeWritesAndFlushesTruncatedEof() = withPipe { readFd, writeFd, closeWrite ->
        val source = PosixFdCharSource(readFd)
        val utf8 = "aé漢字🙂".encodeToByteArray()

        writeAll(writeFd, utf8.copyOfRange(0, 2))
        assertEquals("a", source.next())

        writeAll(writeFd, utf8.copyOfRange(2, 6))
        assertEquals("é漢", source.next())

        writeAll(writeFd, utf8.copyOfRange(6, 11))
        assertEquals("字", source.next())

        writeAll(writeFd, utf8.copyOfRange(11, utf8.size))
        assertEquals("🙂", source.next())

        writeAll(writeFd, byteArrayOf(0xF0.toByte(), 0x9F.toByte()))
        closeWrite()
        assertEquals("\uFFFD", source.next())
        assertNull(source.next())
    }

    @Test
    fun closingStopsFutureReadsWithoutClosingDescriptor() = withPipe { readFd, writeFd, _ ->
        val source = PosixFdCharSource(readFd)
        writeAll(writeFd, "first".encodeToByteArray())
        assertEquals("first", source.next())

        source.close()
        writeAll(writeFd, "second".encodeToByteArray())
        assertNull(source.next())

        val secondSource = PosixFdCharSource(readFd)
        assertEquals("second", secondSource.next())
    }

    private fun withPipe(block: (readFd: Int, writeFd: Int, closeWrite: () -> Unit) -> Unit) = memScoped {
        val fds = allocArray<IntVar>(2)
        assertEquals(0, pipe(fds))
        val readFd = fds[0]
        val writeFd = fds[1]
        var writeClosed = false
        val closeWrite = {
            if (!writeClosed) {
                writeClosed = true
                close(writeFd)
            }
        }
        try {
            block(readFd, writeFd, closeWrite)
        } finally {
            close(readFd)
            closeWrite()
        }
    }

    private fun writeAll(fd: Int, bytes: ByteArray) {
        var offset = 0
        bytes.usePinned { pinned ->
            while (offset < bytes.size) {
                val written = write(fd, pinned.addressOf(offset), (bytes.size - offset).convert()).toInt()
                check(written > 0) { "pipe write failed" }
                offset += written
            }
        }
    }
}
