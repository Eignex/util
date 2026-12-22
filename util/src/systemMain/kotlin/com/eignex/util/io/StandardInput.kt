package com.eignex.util.io

/**
 * Open streamed UTF-8 input from the process's standard input without buffering to end of file.
 * Each [CharSource.next] call returns characters as soon as bytes are available, preserving
 * multibyte UTF-8 characters across chunk boundaries without waiting for a newline or EOF.
 * Closing the returned source stops future reads without closing the underlying standard input stream.
 * Available on JVM and POSIX Native targets.
 */
expect fun openStandardInput(): CharSource

// Hold back only a trailing incomplete valid UTF-8 prefix (1..3 bytes) so chunk boundaries
// never split a multibyte character into replacement characters.
internal fun completeUtf8PrefixLength(bytes: ByteArray, length: Int): Int {
    if (length <= 0) return 0
    val minStart = maxOf(0, length - MAX_UTF8_BYTES)
    var start = length - 1
    while (start > minStart && (bytes[start].toInt() and CONTINUATION_MASK) == CONTINUATION_TAG) {
        start--
    }
    val expected = utf8SequenceLength(bytes[start].toInt() and BYTE_MASK) ?: return length
    return if (length - start < expected) start else length
}

private fun utf8SequenceLength(lead: Int): Int? = when (lead) {
    in 0x00..0x7F -> 1
    in 0xC2..0xDF -> 2
    in 0xE0..0xEF -> 3
    in 0xF0..0xF4 -> 4
    else -> null
}

private const val MAX_UTF8_BYTES = 4
private const val BYTE_MASK = 0xFF
private const val CONTINUATION_MASK = 0xC0
private const val CONTINUATION_TAG = 0x80
