package com.eignex.util.numbers

/**
 * Stateful O(1)-per-step iterator yielding the Luby restart sequence
 * `1, 1, 2, 1, 1, 2, 4, 1, 1, 2, 1, 1, 2, 4, 8, ...` via Knuth's reluctant-doubling recurrence.
 *
 * Reference: Luby, Sinclair, and Zuckerman, "Optimal speedup of Las Vegas algorithms",
 * Information Processing Letters 47(4), 1993.
 */
class LubyIterator {
    private var u = 1L
    private var v = 1L

    /** Current positive term of the Luby sequence. */
    val value: Long get() = v

    /** Advance to the next term of the sequence in O(1) time. */
    fun advance() {
        if ((u and -u) == v) {
            u += 1
            v = 1
        } else {
            v *= 2
        }
    }

    /** Reset the iterator back to the initial term (`1L`). */
    fun reset() {
        u = 1
        v = 1
    }
}
