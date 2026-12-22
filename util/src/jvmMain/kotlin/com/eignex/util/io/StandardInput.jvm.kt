package com.eignex.util.io

import java.io.InputStream
import java.io.InputStreamReader

/** Open streamed UTF-8 input from [System.in]; closing stops reads without closing [System.in]. */
actual fun openStandardInput(): CharSource = StreamCharSource(System.`in`)

private class StreamCharSource(input: InputStream) : CharSource {
    private val reader = InputStreamReader(input, Charsets.UTF_8)
    private val buffer = CharArray(BUFFER_SIZE)
    private var done = false

    override fun next(): String? {
        if (done) return null
        val count = reader.read(buffer)
        if (count < 0) {
            done = true
            return null
        }
        return String(buffer, 0, count)
    }

    override fun close() {
        done = true
    }

    private companion object {
        private const val BUFFER_SIZE = 8 * 1024
    }
}
