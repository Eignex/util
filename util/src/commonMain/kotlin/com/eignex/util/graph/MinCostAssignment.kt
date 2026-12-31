package com.eignex.util.graph

import com.eignex.util.arrays.emptyIntArray
import com.eignex.util.collections.IntArrayDeque
import com.eignex.util.collections.IntArrayList
import com.eignex.util.collections.LongArrayList
import com.eignex.util.numbers.CheckedLongOverflowException
import com.eignex.util.numbers.addExact
import com.eignex.util.numbers.subExact

/**
 * Exact minimum-cost bipartite assignment over `Long` edge costs: assigns each of [numVars]
 * left-hand items to a distinct right-hand value in `0 until numValues` using options added via
 * [addOption].
 *
 * Solved by successive shortest augmenting paths with SPFA (Bellman-Ford queue), supporting
 * negative edge costs directly. Cost arithmetic is checked and throws
 * [CheckedLongOverflowException] on overflow. Instances are single-use: call [addOption] before
 * calling [solve] at most once; pass a shared [Edges] buffer to reuse allocations across solves.
 */
class MinCostAssignment(private val numVars: Int, private val numValues: Int, edges: Edges) {
    /** Create an assignment instance allocating edge buffers sized for [optionCount] options. */
    constructor(numVars: Int, numValues: Int, optionCount: Int = 0) : this(
        numVars,
        numValues,
        Edges(
            requireNonNegativeEdgePairs(numVars, numValues, optionCount),
        ),
    )

    /** Reusable residual-graph edge buffers shared across sequential [MinCostAssignment] solves. */
    class Edges(edgePairs: Int) {
        init {
            require(edgePairs >= 0 && edgePairs <= Int.MAX_VALUE / 2) { "Invalid edgePairs: $edgePairs" }
        }

        internal val to = IntArrayList(2 * edgePairs)
        internal val cap = IntArrayList(2 * edgePairs)
        internal val cost = LongArrayList(2 * edgePairs)
        internal val nextEdge = IntArrayList(2 * edgePairs)
    }

    init {
        require(numVars >= 0) { "numVars must be non-negative: $numVars" }
        require(numValues >= 0) { "numValues must be non-negative: $numValues" }
        require(numVars <= Int.MAX_VALUE - 2 - numValues) { "Node count overflows Int" }
    }

    private val source = 0
    private val sink = 1
    private val nodeCount = 2 + numVars + numValues

    private fun varNode(i: Int) = 2 + i
    private fun valueNode(j: Int) = 2 + numVars + j

    // Residual graph as parallel edge arrays; edge e and e xor 1 are forward/back partners.
    private val to = edges.to
    private val cap = edges.cap
    private val cost = edges.cost
    private val nextEdge = edges.nextEdge
    private val head = IntArray(nodeCount) { -1 }
    private var solved = false

    init {
        to.clear()
        cap.clear()
        cost.clear()
        nextEdge.clear()
        for (i in 0 until numVars) addEdge(source, varNode(i), 1, 0L)
        for (j in 0 until numValues) addEdge(valueNode(j), sink, 1, 0L)
    }

    private fun addEdge(u: Int, v: Int, capacity: Int, edgeCost: Long) {
        val reverseCost = subExact(0L, edgeCost)
        to.add(v)
        cap.add(capacity)
        cost.add(edgeCost)
        nextEdge.add(head[u])
        head[u] = to.size - 1
        to.add(u)
        cap.add(0)
        cost.add(reverseCost)
        nextEdge.add(head[v])
        head[v] = to.size - 1
    }

    /**
     * Add an allowable assignment of item [varIdx] to value [valueIdx] at cost [optionCost].
     *
     * @throws CheckedLongOverflowException if `-optionCost` overflows [Long] (i.e. `Long.MIN_VALUE`).
     */
    fun addOption(varIdx: Int, valueIdx: Int, optionCost: Long) {
        check(!solved) { "Cannot add options after solve()" }
        require(varIdx in 0 until numVars) { "varIdx $varIdx outside 0 until $numVars" }
        require(valueIdx in 0 until numValues) { "valueIdx $valueIdx outside 0 until $numValues" }
        addEdge(varNode(varIdx), valueNode(valueIdx), 1, optionCost)
    }

    /** Outcome of [MinCostAssignment.solve]. */
    class Result(
        /** True when all items were matched to distinct values. */
        val feasible: Boolean,
        /** Exact total cost of the minimum-cost matching when [feasible] is true, or `0L` otherwise. */
        val cost: Long,
        /** Assigned value index per item when [feasible] is true, or empty otherwise. */
        val assignedValue: IntArray,
        /** True when [solve] stopped early because its work-admission callback returned `false`. */
        val stopped: Boolean = false,
    ) {
        /** Factory methods for non-feasible [Result] states. */
        companion object {
            /** Return an infeasible result proving no complete distinct assignment exists. */
            fun infeasible(): Result = Result(false, 0L, emptyIntArray(), stopped = false)

            /** Return a stopped result indicating the search ended before proving feasibility or infeasibility. */
            fun stopped(): Result = Result(false, 0L, emptyIntArray(), stopped = true)
        }
    }

    /**
     * Solve the assignment problem once, calling [admitWork] periodically with scanned edge counts.
     * Returns [Result.stopped] when [admitWork] returns `false`, or [Result.infeasible] when fewer
     * than [numVars] items can be matched.
     *
     * @throws IllegalStateException if [solve] has already been called on this instance.
     * @throws CheckedLongOverflowException if path or total costs overflow [Long].
     */
    fun solve(admitWork: (Long) -> Boolean = { true }): Result {
        check(!solved) { "MinCostAssignment can only be solved once" }
        solved = true
        var total = 0L
        val path = PathScratch(nodeCount)
        repeat(numVars) {
            when (shortestPath(path, admitWork)) {
                -1 -> return Result.stopped()
                0 -> return Result.infeasible()
            }
            total = addExact(total, path.dist[sink])
            var v = sink
            while (v != source) {
                val e = path.prevEdge[v]
                cap[e] = cap[e] - 1
                cap[e xor 1] = cap[e xor 1] + 1
                v = to[e xor 1]
            }
        }
        val assigned = IntArray(numVars) { -1 }
        for (i in 0 until numVars) {
            var e = head[varNode(i)]
            while (e != -1) {
                val target = to[e]
                if (target != source && cap[e] == 0 && (e and 1) == 0) {
                    assigned[i] = target - (2 + numVars)
                    break
                }
                e = nextEdge[e]
            }
        }
        return Result(true, total, assigned)
    }

    private class PathScratch(nodeCount: Int) {
        val prevEdge = IntArray(nodeCount)
        val dist = LongArray(nodeCount)
        val reached = BooleanArray(nodeCount)
        val inQueue = BooleanArray(nodeCount)
        val queue = IntArrayDeque(nodeCount)
    }

    // Returns 1 if `sink` is reachable, 0 if not, or -1 if `admitWork` stopped the traversal.
    private fun shortestPath(path: PathScratch, admitWork: (Long) -> Boolean): Int = with(path) {
        // An interrupted traversal may leave vertices queued, so clear queue and flags upfront.
        queue.clear()
        inQueue.fill(false)
        reached.fill(false)
        dist[source] = 0L
        reached[source] = true
        queue.addLast(source)
        inQueue[source] = true
        while (queue.isNotEmpty()) {
            val u = queue.removeFirst()
            inQueue[u] = false
            val du = dist[u]
            var e = head[u]
            var scanned = 0L
            while (e != -1) {
                scanned++
                if ((scanned and 0xFFL) == 0L) {
                    if (!admitWork(scanned)) return -1
                    scanned = 0L
                }
                if (cap[e] > 0) {
                    val nd = addExact(du, cost[e])
                    if (!reached[to[e]] || nd < dist[to[e]]) {
                        dist[to[e]] = nd
                        reached[to[e]] = true
                        prevEdge[to[e]] = e
                        if (!inQueue[to[e]]) {
                            queue.addLast(to[e])
                            inQueue[to[e]] = true
                        }
                    }
                }
                e = nextEdge[e]
            }
            if (!admitWork(scanned.coerceAtLeast(1L))) return -1
        }
        if (reached[sink]) 1 else 0
    }

    private companion object {
        fun requireNonNegativeEdgePairs(numVars: Int, numValues: Int, optionCount: Int): Int {
            require(numVars >= 0 && numValues >= 0 && optionCount >= 0) {
                "Counts must be non-negative: numVars=$numVars, numValues=$numValues, optionCount=$optionCount"
            }
            val total = numVars.toLong() + numValues.toLong() + optionCount.toLong()
            require(total <= Int.MAX_VALUE / 2) { "Edge count exceeds supported capacity: $total" }
            return total.toInt()
        }
    }
}
