package com.eignex.util.graph

import com.eignex.util.runtime.identityHash

/**
 * Return whether two graphs rooted at [left] and [right] are structurally equal without recursion.
 * [sameNode] compares node payloads excluding [children]. Previously compared reference pairs are
 * memoized by object identity so shared subgraphs do not cause exponential traversal or invoke
 * recursive structural `hashCode()`. Available on JVM and Native targets.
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
    override fun hashCode(): Int = 31 * identityHash(first) + identityHash(second)

    override fun equals(other: Any?): Boolean =
        other is IdentityNodePair && first === other.first && second === other.second
}
