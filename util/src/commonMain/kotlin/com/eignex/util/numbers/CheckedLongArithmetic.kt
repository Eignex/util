package com.eignex.util.numbers

/** `a + b`, or `null` on 64-bit overflow. */
fun addExactOrNull(a: Long, b: Long): Long? = checkedAdd(a, b) { return null }

/** `a - b`, or `null` on 64-bit overflow. */
fun subExactOrNull(a: Long, b: Long): Long? = checkedSub(a, b) { return null }

/** `a * b`, or `null` on 64-bit overflow. */
fun mulExactOrNull(a: Long, b: Long): Long? = checkedMul(a, b) { return null }

/**
 * Return `a + b` exactly, or invoke [overflow] once if the result is outside the [Long] range.
 * The inline callback can supply a fallback value or return from the caller.
 */
inline fun checkedAdd(a: Long, b: Long, overflow: () -> Long): Long {
    val result = a + b
    return if ((a xor result) and (b xor result) < 0L) overflow() else result
}

/**
 * Return `a - b` exactly, or invoke [overflow] once if the result is outside the [Long] range.
 * The inline callback can supply a fallback value or return from the caller.
 */
inline fun checkedSub(a: Long, b: Long, overflow: () -> Long): Long {
    val result = a - b
    return if ((a xor b) and (a xor result) < 0L) overflow() else result
}

/**
 * Return `a * b` exactly, or invoke [overflow] once if the result is outside the [Long] range.
 * The inline callback can supply a fallback value or return from the caller.
 */
inline fun checkedMul(a: Long, b: Long, overflow: () -> Long): Long {
    if (((a xor (a shr 63)) or (b xor (b shr 63))) ushr 31 == 0L) return a * b
    if (a == 0L || b == 0L) return 0L
    val result = a * b
    return if (result / a != b || (a == -1L && b == Long.MIN_VALUE)) overflow() else result
}
