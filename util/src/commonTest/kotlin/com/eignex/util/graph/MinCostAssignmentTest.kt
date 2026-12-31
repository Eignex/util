package com.eignex.util.graph

import com.eignex.util.numbers.CheckedLongOverflowException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MinCostAssignmentTest {
    @Test
    fun `reused edges isolate residual flows across different block sizes`() {
        val edges = MinCostAssignment.Edges(8)
        val first = MinCostAssignment(2, 3, edges)
        first.addOption(0, 2, -4)
        first.addOption(1, 0, 3)
        val prior = first.solve()

        val second = MinCostAssignment(1, 2, edges)
        second.addOption(0, 1, 7)
        val result = second.solve()

        assertEquals(7L, result.cost)
        assertEquals(listOf(1), result.assignedValue.toList())
        assertEquals(listOf(2, 0), prior.assignedValue.toList())
    }

    @Test
    fun `assignment is infeasible when no perfect matching exists`() {
        val a = MinCostAssignment(2, 2)
        a.addOption(0, 0, 1)
        a.addOption(1, 0, 1)
        val res = a.solve()
        assertFalse(res.feasible)
        assertFalse(res.stopped)
    }

    @Test
    fun `work admission stop reports stopped rather than infeasible`() {
        val a = MinCostAssignment(2, 2)
        a.addOption(0, 0, 1)
        a.addOption(1, 1, 2)
        val res = a.solve { false }
        assertFalse(res.feasible)
        assertTrue(res.stopped)
    }

    @Test
    fun `later augmentation reroutes a cheaper earlier match`() {
        val assignment = MinCostAssignment(3, 3, optionCount = 5)
        assignment.addOption(0, 0, -5)
        assignment.addOption(0, 1, 2)
        assignment.addOption(1, 1, -3)
        assignment.addOption(1, 2, 4)
        assignment.addOption(2, 0, 1)

        val result = assignment.solve()

        assertTrue(result.feasible)
        assertEquals(7L, result.cost)
        assertEquals(listOf(1, 2, 0), result.assignedValue.toList())
    }

    @Test
    fun `large representable costs preserve feasible assignments`() {
        for (cost in longArrayOf(Long.MAX_VALUE / 4 - 1, Long.MAX_VALUE / 4, Long.MAX_VALUE / 4 + 1, Long.MAX_VALUE)) {
            val assignment = MinCostAssignment(1, 1)
            assignment.addOption(0, 0, cost)

            val result = assignment.solve()

            assertTrue(result.feasible, "cost $cost")
            assertEquals(cost, result.cost)
            assertEquals(0, result.assignedValue[0])
        }
    }

    @Test
    fun `unrepresentable reverse costs fail through checked overflow`() {
        val assignment = MinCostAssignment(1, 1)

        assertFailsWith<CheckedLongOverflowException> {
            assignment.addOption(0, 0, Long.MIN_VALUE)
        }
    }

    @Test
    fun `single-use instance rejects second solve or post-solve options`() {
        val assignment = MinCostAssignment(1, 1)
        assignment.addOption(0, 0, 5)
        assertTrue(assignment.solve().feasible)

        assertFailsWith<IllegalStateException> { assignment.solve() }
        assertFailsWith<IllegalStateException> { assignment.addOption(0, 0, 1) }
    }
}
