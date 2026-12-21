package com.eignex.util.collections.internals

import com.eignex.util.arrays.emptyBooleanArray
import com.eignex.util.arrays.emptyIntArray
import com.eignex.util.collections.IntConsumer

// An empty key array denotes dense offsets. Keep the payload in its original primitive array type.
internal inline fun <Values, MapType> buildIntKeyMap(
    keys: IntArray,
    denseThreshold: Int,
    allocate: (Int) -> Values,
    store: (Values, slot: Int, source: Int) -> Unit,
    finish: (minKey: Int, IntArray, Values, BooleanArray, size: Int) -> MapType,
): MapType {
    if (keys.isEmpty()) return finish(0, emptyIntArray(), allocate(0), emptyBooleanArray(), 0)
    var lo = keys[0]
    var hi = lo
    for (key in keys) {
        if (key < lo) lo = key
        if (key > hi) hi = key
    }
    val range = hi.toLong() - lo + 1
    val dense = range <= Int.MAX_VALUE && range <= denseThreshold.toLong() * keys.size
    val capacity = if (dense) range.toInt() else openAddressingCapacity(keys.size)
    val storedKeys = if (dense) emptyIntArray() else IntArray(capacity)
    val present = BooleanArray(capacity)
    val values = allocate(capacity)
    var size = 0
    for (i in keys.indices) {
        val key = keys[i]
        val slot = if (dense) key - lo else intKeySlot(storedKeys, present, capacity - 1, key) {}
        if (!present[slot]) {
            if (!dense) storedKeys[slot] = key
            present[slot] = true
            size++
        }
        store(values, slot, i)
    }
    return finish(lo, storedKeys, values, present, size)
}

internal fun immutableIntKeySlot(minKey: Int, keys: IntArray, present: BooleanArray, key: Int): Int {
    if (keys.isEmpty()) {
        val slot = key.toLong() - minKey
        return if (slot >= 0L && slot < present.size && present[slot.toInt()]) slot.toInt() else -1
    }
    findIntKey(keys, present, keys.size - 1, key) { return it }
    return -1
}

internal fun forEachImmutableIntKey(minKey: Int, keys: IntArray, present: BooleanArray, action: IntConsumer) {
    if (keys.isNotEmpty()) return forEachIntKey(keys, present, action)
    for (slot in present.indices) if (present[slot]) action.accept(minKey + slot)
}
