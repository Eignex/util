package com.eignex.util.graph

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostOrderTest {
    private class Expr(val label: String, val kids: List<Expr> = emptyList())

    @Test
    fun `foldGraph evaluates shared DAG nodes once while foldTree visits each occurrence`() {
        val leaf = Expr("x")
        val mid = Expr("+", listOf(leaf, leaf))
        val root = Expr("*", listOf(mid, mid))

        var graphCombines = 0
        val graphVal = foldGraph<Expr, Int>(root, {}, { it.kids }) { _, values ->
            graphCombines++
            if (values.isEmpty()) 1 else values.sum()
        }
        var treeCombines = 0
        val treeVal = foldTree<Expr, Int>(root, {}, { it.kids }) { _, values ->
            treeCombines++
            if (values.isEmpty()) 1 else values.sum()
        }

        assertEquals(4, graphVal)
        assertEquals(3, graphCombines)
        assertEquals(4, treeVal)
        assertEquals(7, treeCombines)
    }

    @Test
    fun `graphsEqual compares shared DAGs structurally without exponential traversal`() {
        fun buildDag(depth: Int, leafLabel: String): Expr {
            var cur = Expr(leafLabel)
            repeat(depth) { cur = Expr("n$it", listOf(cur, cur)) }
            return cur
        }

        val left = buildDag(24, "a")
        val same = buildDag(24, "a")
        val diff = buildDag(24, "b")

        assertTrue(graphsEqual(left, same, { it.kids }) { a, b -> a.label == b.label })
        assertFalse(graphsEqual(left, diff, { it.kids }) { a, b -> a.label == b.label })
    }
}
