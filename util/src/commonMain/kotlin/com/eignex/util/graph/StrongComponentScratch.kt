package com.eignex.util.graph

import com.eignex.util.collections.IntArrayList

/**
 * Reusable workspace and resumable traversal state for iterative Tarjan strongly connected
 * components over vertices `0 until total` (with `total <= capacity`).
 */
class StrongComponentScratch(
    /** Maximum number of vertices supported by this workspace. */
    val capacity: Int,
) {
    init {
        require(capacity >= 0) { "Capacity must be non-negative: $capacity" }
    }

    /** Discovery index per vertex (`-1` when unvisited, [capacity] once popped into a component). */
    // Unvisited nodes have index -1. Popped nodes use index.size so they cannot lower any live lowlink.
    val index: IntArray = IntArray(capacity)

    /** Lowest reachable discovery index per vertex during the active DFS. */
    val lowlink: IntArray = IntArray(capacity)

    /** Explicit stack of vertices belonging to unfinished strongly connected components. */
    val tarjanStack: IntArray = IntArray(capacity)

    /** Explicit DFS call stack of active vertices. */
    val callStack: IntArray = IntArray(capacity)

    /** Saved outgoing-edge cursor per frame of [callStack]. */
    val iterStack: IntArray = IntArray(capacity)

    /** Vertex count of the active resumable walk, or `-1` when no walk is in progress. */
    var activeTotal: Int = -1
        private set

    /** Next candidate root vertex index. */
    var start: Int = 0
        private set

    /** Current top frame index of [callStack], or `-1` between DFS roots. */
    var depth: Int = -1
        private set

    /** Current number of vertices on [tarjanStack]. */
    var stackTop: Int = 0
        private set

    /** Next discovery index to assign. */
    var nextIndex: Int = 0
        private set

    /** Number of strongly connected components completed so far. */
    var nextScc: Int = 0
        private set

    /** Number of vertices written into the optional `sccNodes` output buffer so far. */
    var memberCount: Int = 0
        private set

    /** Mark all vertices in `0 until total` unvisited and start a fresh traversal state. */
    fun reset(total: Int) {
        require(total in 0..capacity) { "total ($total) must be in 0..$capacity" }
        index.fill(-1, 0, total)
        beginSparse(total)
    }

    /**
     * Start a traversal over `0 until total` without filling [index], for callers that already
     * initialized [index] for the active vertices.
     */
    fun beginSparse(total: Int) {
        require(total in 0..capacity) { "total ($total) must be in 0..$capacity" }
        activeTotal = total
        start = 0
        depth = -1
        stackTop = 0
        nextIndex = 0
        nextScc = 0
        memberCount = 0
    }

    /** Mark any in-progress resumable walk inactive so the next call starts fresh. */
    fun clear() {
        activeTotal = -1
    }

    /** Save explicit DFS cursors before pausing a resumable traversal. */
    @Suppress("LongParameterList")
    fun save(start: Int, depth: Int, stackTop: Int, nextIndex: Int, nextScc: Int, memberCount: Int) {
        this.start = start
        this.depth = depth
        this.stackTop = stackTop
        this.nextIndex = nextIndex
        this.nextScc = nextScc
        this.memberCount = memberCount
    }
}

/**
 * Label the strongly connected components of vertices `0 until total` from adjacency lists [adj]
 * into [sccId] in completion order (reverse topological order of the condensation DAG), returning
 * the component count. [target] maps each entry in [adj] to its head vertex, or to a negative
 * value to skip the edge; [root] runs before each new DFS root.
 */
@Suppress("LongParameterList")
inline fun labelStrongComponents(
    adj: Array<IntArrayList>,
    total: Int,
    scratch: StrongComponentScratch,
    sccId: IntArray,
    root: () -> Unit = {},
    target: (Int) -> Int,
): Int = labelStrongComponents(
    total,
    scratch,
    sccId,
    root = root,
    first = { node -> if (adj[node].isEmpty()) -1 else 0 },
    next = { node, position -> if (position + 1 < adj[node].size) position + 1 else -1 },
    target = { node, position -> target(adj[node][position]) },
)

/**
 * Label the strongly connected components of vertices `0 until total` into [sccId] using iterative
 * Tarjan DFS over cursor-defined outgoing edges, returning the component count in completion order
 * (reverse topological order of the condensation DAG).
 *
 * Outgoing edges of vertex `v` start at `first(v)` and advance via `next(v, cursor)` while
 * non-negative; `target(v, cursor)` yields the head vertex or a negative value to skip.
 *
 * Reference: Tarjan, "Depth-first search and linear graph algorithms", SIAM J. Comput. 1(2), 1972.
 */
@Suppress("LongParameterList")
inline fun labelStrongComponents(
    total: Int,
    scratch: StrongComponentScratch,
    sccId: IntArray,
    root: () -> Unit = {},
    first: (Int) -> Int,
    next: (Int, Int) -> Int,
    target: (Int, Int) -> Int,
): Int {
    scratch.reset(total)
    return resumeStrongComponents(
        total,
        scratch,
        sccId,
        stop = { false },
        root = root,
        first = first,
        next = next,
        target = target,
    )
}

/**
 * Continue an iterative Tarjan strongly-connected-components walk on [scratch], initializing when
 * inactive and saving traversal state whenever [stop] returns `true` before a root or edge.
 *
 * Returns the component count on completion (with each vertex's component written to [sccId], and
 * optionally grouped vertex lists in [sccNodes] delimited by [sccEnd]), or `-1` when paused.
 */
@Suppress("CyclomaticComplexMethod", "LongMethod", "LongParameterList", "NestedBlockDepth", "ReturnCount")
inline fun resumeStrongComponents(
    total: Int,
    scratch: StrongComponentScratch,
    sccId: IntArray,
    sccNodes: IntArray? = null,
    sccEnd: IntArray? = null,
    stop: () -> Boolean = { false },
    root: () -> Unit = {},
    first: (Int) -> Int,
    next: (Int, Int) -> Int,
    target: (Int, Int) -> Int,
): Int {
    require(total in 0..scratch.capacity) { "total ($total) must be in 0..${scratch.capacity}" }
    require(sccId.size >= total) { "sccId size (${sccId.size}) must be at least total ($total)" }
    if (sccNodes != null) require(sccNodes.size >= total) { "sccNodes size must be at least $total" }
    if (sccEnd != null) require(sccEnd.size >= total) { "sccEnd size must be at least $total" }
    if (scratch.activeTotal != total) scratch.reset(total)
    val index = scratch.index
    val lowlink = scratch.lowlink
    val tarjanStack = scratch.tarjanStack
    val callStack = scratch.callStack
    val iterStack = scratch.iterStack
    var start = scratch.start
    var depth = scratch.depth
    var stackTop = scratch.stackTop
    var nextIndex = scratch.nextIndex
    var nextScc = scratch.nextScc
    var memberCount = scratch.memberCount
    var entered = -1
    while (true) {
        if (depth < 0) {
            while (start < total && index[start] != -1) start++
            if (start >= total) {
                scratch.clear()
                return nextScc
            }
            if (stop()) {
                scratch.save(start, depth, stackTop, nextIndex, nextScc, memberCount)
                return -1
            }
            root()
            entered = start
            start++
        }
        while (true) {
            if (entered >= 0) {
                depth++
                callStack[depth] = entered
                iterStack[depth] = first(entered)
                index[entered] = nextIndex
                lowlink[entered] = nextIndex
                nextIndex++
                tarjanStack[stackTop++] = entered
                entered = -1
            }
            val v = callStack[depth]
            var cursor = iterStack[depth]
            var w = -1
            while (w < 0 && cursor >= 0) {
                if (stop()) {
                    iterStack[depth] = cursor
                    scratch.save(start, depth, stackTop, nextIndex, nextScc, memberCount)
                    return -1
                }
                w = target(v, cursor)
                cursor = next(v, cursor)
            }
            if (w >= 0) {
                iterStack[depth] = cursor
                if (index[w] == -1) {
                    entered = w
                } else if (index[w] < lowlink[v]) {
                    lowlink[v] = index[w]
                }
            } else {
                if (lowlink[v] == index[v]) {
                    while (true) {
                        val member = tarjanStack[--stackTop]
                        index[member] = index.size
                        sccId[member] = nextScc
                        if (sccNodes != null) sccNodes[memberCount] = member
                        memberCount++
                        if (member == v) break
                    }
                    if (sccEnd != null) sccEnd[nextScc] = memberCount
                    nextScc++
                }
                depth--
                if (depth < 0) break
                val parent = callStack[depth]
                if (lowlink[v] < lowlink[parent]) lowlink[parent] = lowlink[v]
            }
        }
    }
}
