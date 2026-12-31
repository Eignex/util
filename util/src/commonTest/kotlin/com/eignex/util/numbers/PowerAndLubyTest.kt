package com.eignex.util.numbers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PowerAndLubyTest {
    @Test
    fun `powerBySquaring computes exact powers and skips final unused squaring`() {
        var steps = 0
        var mults = 0
        val result = powerBySquaring(3L, 1L, 10, { steps++ }) { a, b ->
            mults++
            a * b
        }

        assertEquals(59_049L, result)
        assertEquals(4, steps)
        assertEquals(5, mults)
        assertEquals(1L, powerBySquaring(7L, 1L, 0) { a, b -> a * b })
        assertFailsWith<IllegalArgumentException> { powerBySquaring(2L, 1L, -1) { a, b -> a * b } }
    }

    @Test
    fun `LubyIterator yields the canonical prefix and resets`() {
        val luby = LubyIterator()
        val terms = List(15) { luby.value.also { luby.advance() } }
        assertEquals(listOf(1L, 1, 2, 1, 1, 2, 4, 1, 1, 2, 1, 1, 2, 4, 8), terms)

        luby.reset()
        assertEquals(listOf(1L, 1, 2), List(3) { luby.value.also { luby.advance() } })
    }
}
