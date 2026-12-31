package com.eignex.util.graph

/**
 * Evaluate a DAG rooted at [root] bottom-up on an explicit stack, memoizing every completed node
 * in the receiver map so shared subgraphs and subsequent roots reuse results without deep call
 * stacks. Invokes [step] on each stack visit and passes child values in [children] order to [combine].
 */
inline fun <N, V> MutableMap<N, V>.postOrder(
    root: N,
    step: () -> Unit,
    children: (N) -> List<N>,
    combine: (N, List<V>) -> V,
): V = postOrder(root, { it }, step, children, combine)

/**
 * Evaluate a DAG rooted at [root] bottom-up on an explicit stack, memoizing completed nodes in the
 * receiver map under `key(node)`. Invokes [step] on each stack visit and passes child values in
 * [children] order to [combine].
 */
inline fun <K, N, V> MutableMap<K, V>.postOrder(
    root: N,
    key: (N) -> K,
    step: () -> Unit,
    children: (N) -> List<N>,
    combine: (N, List<V>) -> V,
): V {
    val work = ArrayDeque<Pair<N, Boolean>>()
    work.addLast(root to false)
    while (work.isNotEmpty()) {
        step()
        val (node, ready) = work.removeLast()
        val nodeKey = key(node)
        if (nodeKey in this) continue
        val operands = children(node)
        if (!ready && operands.isNotEmpty()) {
            work.addLast(node to true)
            for (operand in operands.asReversed()) work.addLast(operand to false)
            continue
        }
        this[nodeKey] = combine(node, operands.map { getValue(key(it)) })
    }
    return getValue(key(root))
}

/**
 * Evaluate a single-root DAG bottom-up on an explicit stack with per-call memoization, invoking
 * [step] on each stack visit and [combine] once per distinct reachable node.
 */
inline fun <N, V> foldGraph(
    root: N,
    step: () -> Unit,
    children: (N) -> List<N>,
    combine: (N, List<V>) -> V,
): V = HashMap<N, V>().postOrder(root, step, children, combine)

/**
 * Evaluate a tree rooted at [root] bottom-up on an explicit stack without memoization, evaluating
 * every occurrence separately. Invokes [step] on each stack visit and passes child values in
 * [children] order to [combine].
 */
inline fun <N, V> foldTree(
    root: N,
    step: () -> Unit,
    children: (N) -> List<N>,
    combine: (N, List<V>) -> V,
): V {
    val work = ArrayDeque<Pair<N, Boolean>>()
    val values = ArrayDeque<V>()
    work.addLast(root to false)
    while (work.isNotEmpty()) {
        step()
        val (node, ready) = work.removeLast()
        val operands = children(node)
        if (!ready && operands.isNotEmpty()) {
            work.addLast(node to true)
            for (operand in operands.asReversed()) work.addLast(operand to false)
            continue
        }
        values.addLast(combine(node, List(operands.size) { values.removeLast() }.reversed()))
    }
    return values.single()
}

/**
 * Return whether two graphs rooted at [left] and [right] are structurally equal without recursion.
 * [sameNode] compares node payloads excluding [children]. Previously compared reference pairs are
 * memoized so shared subgraphs do not cause exponential traversal.
 */
inline fun <N : Any> graphsEqual(
    left: N,
    right: N,
    children: (N) -> List<N>,
    sameNode: (N, N) -> Boolean,
): Boolean {
    val work = ArrayDeque<Pair<N, N>>()
    val seen = HashSet<IdentityNodePair>()
    work.addLast(left to right)
    while (work.isNotEmpty()) {
        val (first, second) = work.removeLast()
        if (first === second || !seen.add(IdentityNodePair(first, second))) continue
        if (!sameNode(first, second)) return false
        val firstOperands = children(first)
        val secondOperands = children(second)
        if (firstOperands.size != secondOperands.size) return false
        for (index in firstOperands.indices) work.addLast(firstOperands[index] to secondOperands[index])
    }
    return true
}

@PublishedApi
internal class IdentityNodePair(private val first: Any, private val second: Any) {
    override fun hashCode(): Int = 31 * first.hashCode() + second.hashCode()

    override fun equals(other: Any?): Boolean =
        other is IdentityNodePair && first === other.first && second === other.second
}
