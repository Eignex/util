package com.eignex.util.collections.internals

// Leave space for array headers on runtimes that cannot allocate Int.MAX_VALUE elements.
private const val SOFT_ARRAY_LIMIT = Int.MAX_VALUE - 8

internal fun grownListCapacity(current: Int, minimum: Long, maximum: Int = Int.MAX_VALUE): Int {
    check(minimum <= maximum) { "List size exceeds the supported range" }
    val doubled = minOf(current * 2L, SOFT_ARRAY_LIMIT.toLong(), maximum.toLong())
    return maxOf(minimum, doubled).toInt()
}
