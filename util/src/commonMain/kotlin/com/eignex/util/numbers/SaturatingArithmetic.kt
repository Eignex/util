package com.eignex.util.numbers

/** `a + b`, saturated to the `Long` range. */
fun saturatedAdd(a: Long, b: Long): Long = checkedAdd(a, b) {
    return if (a < 0L) Long.MIN_VALUE else Long.MAX_VALUE
}

/** `a − b`, saturated to the `Long` range. */
fun saturatedSub(a: Long, b: Long): Long = checkedSub(a, b) {
    return if (a < 0L) Long.MIN_VALUE else Long.MAX_VALUE
}

/** `a · b`, saturated to the `Long` range. */
fun saturatedMul(a: Long, b: Long): Long = checkedMul(a, b) {
    return if ((a < 0L) != (b < 0L)) Long.MIN_VALUE else Long.MAX_VALUE
}

/** `|a − b|`, saturated to `Long.MAX_VALUE`. */
fun saturatedDistance(a: Long, b: Long): Long = if (a >= b) saturatedSub(a, b) else saturatedSub(b, a)
