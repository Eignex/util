package com.eignex.util.collections

import com.eignex.util.arrays.emptyLongArray
import com.eignex.util.collections.internals.buildIntKeyMap
import com.eignex.util.collections.internals.forEachImmutableIntKey
import com.eignex.util.collections.internals.immutableIntKeySlot

/**
 * Read-only primitive Int-to-Long map. [build] selects a dense offset array or sparse
 * linear-probed table. Missing keys return [absent]; [contains] distinguishes absence from stored values.
 */
class IntLongMap private constructor(
    private val minKey: Int,
    private val keys: IntArray,
    private val values: LongArray,
    private val present: BooleanArray,
    private val absent: Long,
    override val size: Int,
) : IntLongLookup {
    override fun containsKey(key: Int): Boolean = contains(key)

    override fun forEachKey(action: IntConsumer) = forEachImmutableIntKey(minKey, keys, present, action)

    /** Return the value for [key], or the configured absent value when missing. */
    operator fun get(key: Int): Long = getOrDefault(key, absent)

    /** Whether [key] is present, independently of the stored payload. */
    fun contains(key: Int): Boolean = immutableIntKeySlot(minKey, keys, present, key) >= 0

    override fun getOrDefault(key: Int, default: Long): Long {
        val slot = immutableIntKeySlot(minKey, keys, present, key)
        return if (slot >= 0) values[slot] else default
    }

    /** Factories for immutable primitive maps. */
    companion object {
        /**
         * Build from parallel key/value arrays, using dense storage when the key range is at most
         * [denseThreshold] times the entry count. Missing keys return [absent].
         */
        fun build(keys: IntArray, values: LongArray, absent: Long = 0, denseThreshold: Int = 4): IntLongMap {
            require(keys.size == values.size) { "keys/values length mismatch" }
            return buildIntKeyMap(
                keys, denseThreshold,
                allocate = { if (it == 0) emptyLongArray() else LongArray(it) },
                store = { stored, slot, source -> stored[slot] = values[source] },
            ) { minKey, storedKeys, storedValues, present, size ->
                IntLongMap(minKey, storedKeys, storedValues, present, absent, size)
            }
        }
    }
}
