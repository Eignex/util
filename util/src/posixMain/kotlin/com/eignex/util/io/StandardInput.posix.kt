@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.eignex.util.io

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.EINTR
import platform.posix.STDIN_FILENO
import platform.posix.errno
import platform.posix.read
import platform.posix.strerror

/** Open streamed UTF-8 input from standard input; closing stops reads without closing [STDIN_FILENO]. */
actual fun openStandardInput(): CharSource = PosixFdCharSource(STDIN_FILENO)

internal class PosixFdCharSource(private val fd: Int) : CharSource {
    private val buffer = ByteArray(BUFFER_SIZE)
    private var pendingLength = 0
    private var done = false

    override fun next(): String? {
        if (done) return null
        while (true) {
            val count = readAvailable()
            if (count == 0) return drainOnEof()
            val total = pendingLength + count
            val completeEnd = completeUtf8PrefixLength(buffer, total)
            if (completeEnd > 0) return consumeComplete(completeEnd, total)
            pendingLength = total
        }
    }

    override fun close() {
        done = true
        pendingLength = 0
    }

    private fun readAvailable(): Int {
        while (true) {
            val count = buffer.usePinned { pinned ->
                read(fd, pinned.addressOf(pendingLength), (buffer.size - pendingLength).convert())
            }
            if (count >= 0L) return count.toInt()
            if (errno != EINTR) {
                done = true
                val detail = strerror(errno)?.toKString() ?: "error $errno"
                error("Reading standard input failed: $detail")
            }
        }
    }

    private fun drainOnEof(): String? {
        done = true
        if (pendingLength == 0) return null
        val tail = buffer.decodeToString(0, pendingLength)
        pendingLength = 0
        return tail
    }

    private fun consumeComplete(completeEnd: Int, total: Int): String {
        val text = buffer.decodeToString(0, completeEnd)
        val remaining = total - completeEnd
        for (i in 0 until remaining) buffer[i] = buffer[completeEnd + i]
        pendingLength = remaining
        return text
    }

    private companion object {
        private const val BUFFER_SIZE = 8 * 1024
    }
}
