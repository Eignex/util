package com.eignex.util.graph

import com.eignex.util.collections.IntArrayList
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StrongComponentScratchTest {
    @Test
    fun `resuming an interrupted walk matches an uninterrupted walk on cycles and tails`() {
        val total = 10
        val adj = Array(total) { IntArrayList() }
        val edges = listOf(
            0 to 1, 1 to 2, 2 to 0, 1 to 3, 3 to 4, 4 to 3, 2 to 5, 5 to 6, 6 to 7, 7 to 5, 5 to 8,
        )
        for ((from, to) in edges) adj[from].add(to)
        val expected = IntArray(total)
        val expectedCount = labelStrongComponents(adj, total, StrongComponentScratch(total), expected) { it }

        val resumed = IntArray(total)
        val sccNodes = IntArray(total)
        val sccEnd = IntArray(total)
        val scratch = StrongComponentScratch(total)
        var calls = 0
        var count = -1
        while (count < 0 && calls < 64) {
            var steps = 0
            calls++
            count = resumeStrongComponents(
                total, scratch, resumed,
                sccNodes = sccNodes,
                sccEnd = sccEnd,
                stop = { steps >= 1 },
                root = { steps++ },
                first = { node -> if (adj[node].isEmpty()) -1 else 0 },
                next = { node, pos -> if (pos + 1 < adj[node].size) pos + 1 else -1 },
                target = { node, pos ->
                    steps++
                    adj[node][pos]
                },
            )
        }

        assertTrue(calls > 1)
        assertEquals(expectedCount, count)
        assertContentEquals(expected, resumed)
        assertEquals(total, sccEnd[count - 1])
        val seen = BooleanArray(total)
        for (scc in 0 until count) {
            val start = if (scc == 0) 0 else sccEnd[scc - 1]
            for (pos in start until sccEnd[scc]) {
                val node = sccNodes[pos]
                assertEquals(scc, resumed[node])
                seen[node] = true
            }
        }
        assertTrue(seen.all { it })
    }

    @Test
    fun `clearing scratch restarts the component walk after graph changes`() {
        val total = 6
        val adj = Array(total) { IntArrayList() }
        for (i in 0 until total - 1) adj[i].add(i + 1)
        val sccId = IntArray(total)
        val scratch = StrongComponentScratch(total)
        var steps = 0
        val paused = resumeStrongComponents(
            total, scratch, sccId,
            stop = { steps >= 2 },
            root = { steps++ },
            first = { node -> if (adj[node].isEmpty()) -1 else 0 },
            next = { node, pos -> if (pos + 1 < adj[node].size) pos + 1 else -1 },
            target = { node, pos ->
                steps++
                adj[node][pos]
            },
        )
        assertEquals(-1, paused)

        scratch.clear()
        adj[5].add(0)
        val count = resumeStrongComponents(
            total, scratch, sccId,
            first = { node -> if (adj[node].isEmpty()) -1 else 0 },
            next = { node, pos -> if (pos + 1 < adj[node].size) pos + 1 else -1 },
            target = { node, pos -> adj[node][pos] },
        )

        assertEquals(1, count)
        assertContentEquals(IntArray(total) { 0 }, sccId)
    }

    @Test
    fun `sccEnd records cumulative component sizes even when sccNodes is omitted`() {
        val total = 4
        val adj = Array(total) { IntArrayList() }
        adj[0].add(1)
        adj[1].add(0)
        val sccId = IntArray(total)
        val sccEnd = IntArray(total)

        val count = resumeStrongComponents(
            total, StrongComponentScratch(total), sccId,
            sccEnd = sccEnd,
            first = { node -> if (adj[node].isEmpty()) -1 else 0 },
            next = { node, pos -> if (pos + 1 < adj[node].size) pos + 1 else -1 },
            target = { node, pos -> adj[node][pos] },
        )

        assertEquals(3, count)
        assertContentEquals(intArrayOf(2, 3, 4), sccEnd.copyOf(count))
    }

    @Test
    fun `walkStrongComponents visits sparse subsets and reports firstMember and root accurately`() {
        val scratch = StrongComponentScratch(10)
        val subset = intArrayOf(3, 7, 9)
        for (v in subset) scratch.index[v] = -1
        scratch.beginSparse(subset.size)

        val members = IntArray(3)
        val seenFirst = mutableListOf<Int>()
        val seenRoots = mutableListOf<Int>()
        val count = walkStrongComponents(
            subset.size,
            scratch,
            first = { node -> if (node == 3 || node == 7) 0 else -1 },
            next = { _, _ -> -1 },
            target = { node, _ -> if (node == 3) 7 else 3 },
            nodeAt = { subset[it] },
        ) { member, root, _, firstMember ->
            scratch.appendMember(members, member)
            if (firstMember) seenFirst.add(member)
            if (member == root) seenRoots.add(root)
        }

        assertEquals(2, count)
        assertEquals(3, scratch.memberCount)
        assertEquals(listOf(7, 9), seenFirst)
        assertEquals(listOf(3, 9), seenRoots)
    }
}
