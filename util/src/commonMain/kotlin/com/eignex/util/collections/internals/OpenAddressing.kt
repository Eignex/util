package com.eignex.util.collections.internals

// The largest positive power-of-two table has 2^30 slots and must stay at most half full.
private const val MAX_ENTRIES = 1 shl 29

internal fun checkTableInsertion(size: Int) {
    check(size < MAX_ENTRIES) { "Entry count exceeds the supported table range" }
}

/** Next power-of-two capacity that keeps the load factor ≤ 0.5 for [initialCapacity] entries. */
internal fun openAddressingCapacity(initialCapacity: Int): Int {
    require(initialCapacity in 0..MAX_ENTRIES) { "Entry count exceeds the supported table range" }
    var cap = 8
    while (cap < initialCapacity * 2) cap *= 2
    return cap
}

/**
 * Whether an entry at `j` remains reachable with a hole at `i`: its home must lie
 * cyclically within `(i, j]`. Otherwise it must shift into the hole.
 */
internal fun mustStayDuringShift(home: Int, i: Int, j: Int): Boolean =
    if (i <= j) home > i && home <= j else home > i || home <= j

// Preparation and deletion must agree on every move, including clusters that wrap around.
// Charge the terminating empty slot as well as each occupied slot during a funded traversal.
internal inline fun walkBackwardShifts(
    used: BooleanArray,
    mask: Int,
    start: Int,
    home: (Int) -> Int,
    beforeProbe: () -> Unit,
    shift: (from: Int, to: Int) -> Unit,
) {
    var hole = start
    var cursor = start
    while (true) {
        beforeProbe()
        cursor = (cursor + 1) and mask
        if (!used[cursor]) return
        if (mustStayDuringShift(home(cursor), hole, cursor)) continue
        shift(cursor, hole)
        hole = cursor
    }
}
