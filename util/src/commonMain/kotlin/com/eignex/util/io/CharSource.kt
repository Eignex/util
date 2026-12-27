package com.eignex.util.io

/**
 * A forward-only text source whose [next] slices have arbitrary boundaries.
 * Consumers must buffer tokens or lines spanning slices. A source is consumed once.
 * The caller owns the source and closes it with [close] or [useSource], including after early termination.
 */
interface CharSource : AutoCloseable {
    /** The next nonempty slice of characters, or `null` once the input is exhausted. */
    fun next(): String?

    /** Release owned resources. Repeated calls are harmless; subsequent [next] calls return null. */
    override fun close()
}

/** An in-memory [CharSource] over [text], consumed once. */
class StringCharSource(text: String) : CharSource {
    private var remaining: String? = text.ifEmpty { null }

    override fun next(): String? = remaining.also { remaining = null }

    override fun close() {
        remaining = null
    }
}

/** Consume the remaining source into a [String]. */
fun CharSource.readText(): String {
    val first = next() ?: return ""
    val second = next() ?: return first
    val sb = StringBuilder(first).append(second)
    while (true) sb.append(next() ?: return sb.toString())
}

/**
 * Lazily consume lines across chunk boundaries, stripping `\n` and `\r\n` terminators.
 * A final unterminated line is yielded unchanged. This sequence consumes its source once and does not close it;
 * iterate inside [useSource], including when stopping early.
 */
fun CharSource.lineSequence(): Sequence<String> = sequence {
    val carry = StringBuilder()
    while (true) {
        val chunk = next()
        if (chunk == null) {
            if (carry.isNotEmpty()) yield(carry.toString())
            return@sequence
        }
        var start = 0
        while (true) {
            val nl = chunk.indexOf('\n', start)
            if (nl < 0) {
                carry.append(chunk, start, chunk.length)
                break
            }
            val line = if (carry.isEmpty()) {
                chunk.substring(start, nl)
            } else {
                carry.append(chunk, start, nl)
                carry.toString().also { carry.setLength(0) }
            }
            yield(stripCr(line))
            start = nl + 1
        }
    }
}

private fun stripCr(line: String): String =
    if (line.isNotEmpty() && line[line.length - 1] == '\r') line.substring(0, line.length - 1) else line

/**
 * Consume lines across chunk boundaries, stripping `\n` and `\r\n` terminators, and invoke [action] with a
 * backing [CharSequence] and `[start, end)` bounds for each line without allocating a [String] when a line
 * lies within a single chunk. The backing buffer may be reused across calls, so callers that retain text
 * must copy the slice. A final unterminated line is passed unchanged. This consumes the source once and does
 * not close it; iterate inside [useSource], including when stopping early.
 */
inline fun CharSource.forEachLine(action: (buf: CharSequence, start: Int, end: Int) -> Unit) {
    val carry = StringBuilder()
    while (true) {
        val chunk = next()
        if (chunk == null) {
            if (carry.isNotEmpty()) action(carry, 0, carry.length)
            return
        }
        var start = 0
        while (true) {
            val nl = chunk.indexOf('\n', start)
            if (nl < 0) {
                carry.append(chunk, start, chunk.length)
                break
            }
            if (carry.isEmpty()) {
                val end = if (nl > start && chunk[nl - 1] == '\r') nl - 1 else nl
                action(chunk, start, end)
            } else {
                carry.append(chunk, start, nl)
                val end = if (carry[carry.length - 1] == '\r') carry.length - 1 else carry.length
                action(carry, 0, end)
                carry.setLength(0)
            }
            start = nl + 1
        }
    }
}

/** Consume this source and close its resources on success, exceptions and early returns. */
inline fun <T> CharSource.useSource(read: (CharSource) -> T): T = use { read(this) }
