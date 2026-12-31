@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction", "FunctionNaming")

package com.eignex.util.graph

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GraphsEqualTest {
    private data class StructuralNode(val label: String, val kids: List<StructuralNode> = emptyList())

    @Test
    fun `graphsEqual compares shared structural DAGs without recursive payload hashing`() {
        fun buildDag(depth: Int, leafLabel: String): StructuralNode {
            var cur = StructuralNode(leafLabel)
            repeat(depth) { cur = StructuralNode("n$it", listOf(cur, cur)) }
            return cur
        }

        // Depth 40 would take 2^40 steps if structural hashCode() were called.
        val left = buildDag(40, "a")
        val same = buildDag(40, "a")
        val diff = buildDag(40, "b")

        assertTrue(graphsEqual(left, same, { it.kids }) { a, b -> a.label == b.label })
        assertFalse(graphsEqual(left, diff, { it.kids }) { a, b -> a.label == b.label })
    }

    @Test
    fun `graphsEqual compares deep structural chains without stack overflow`() {
        fun buildChain(depth: Int, leafLabel: String): StructuralNode {
            var cur = StructuralNode(leafLabel)
            repeat(depth) { cur = StructuralNode("c$it", listOf(cur)) }
            return cur
        }

        val left = buildChain(15_000, "x")
        val same = buildChain(15_000, "x")
        val diff = buildChain(15_000, "y")

        assertTrue(graphsEqual(left, same, { it.kids }) { a, b -> a.label == b.label })
        assertFalse(graphsEqual(left, diff, { it.kids }) { a, b -> a.label == b.label })
    }
}
