package com.eignex.util.random

import com.eignex.util.concurrent.CellMode
import com.eignex.util.concurrent.SerialCells
import com.eignex.util.hash.splitmix64
import kotlin.random.Random

/**
 * Position of a [CounterRandom]: its [seed], the number of [draws] since construction or the last reset, and the
 * number of child seeds derived as [copies].
 */
data class CounterRandomState(val seed: Long, val draws: Long, val copies: Long)

/**
 * Seeded random stream that mixes an incrementing counter with SplitMix64.
 *
 * [mode] controls storage for draw and child counters. [SerialCells] requires a single owner;
 * atomic cells support concurrent draws, whose assignment to callers depends on scheduling.
 * Calls to [reset] and [state] require exclusive access. This generator is not cryptographically secure.
 */
class CounterRandom(state: CounterRandomState, mode: CellMode = SerialCells) : Random() {
    private val seed = state.seed
    private val draws = mode.newLong(state.draws)

    // Resetting draws must not reuse the seed of an earlier child stream.
    private val copies = mode.newLong(state.copies)

    constructor(seed: Long, mode: CellMode = SerialCells) : this(CounterRandomState(seed, 0L, 0L), mode)

    override fun nextBits(bitCount: Int): Int = splitmix64(seed + draws.addAndGet(1L)).toInt().takeUpperBits(bitCount)

    /** Restart the draw sequence without resetting the child-seed sequence. Requires exclusive access. */
    fun reset() = draws.store(0L)

    /** Derive a child seed, advancing a counter independent of draws and [reset]. */
    fun childSeed(): Long = deriveChildSeed(seed, copies.addAndGet(1L))

    /**
     * Export the position from which a generator built with this state continues the same draws and child seeds.
     * Requires exclusive access; concurrent draws or child seeds can yield counters from different moments.
     */
    fun state(): CounterRandomState = CounterRandomState(seed, draws.load(), copies.load())
}

/** Deterministically mix a parent [seed] and child [ordinal] into a child stream's seed. */
fun deriveChildSeed(seed: Long, ordinal: Long): Long = splitmix64(seed xor splitmix64(ordinal))

// The mask makes zero-bit requests yield zero despite masked shift distances.
private fun Int.takeUpperBits(bitCount: Int): Int = ushr(32 - bitCount) and (-bitCount shr 31)
