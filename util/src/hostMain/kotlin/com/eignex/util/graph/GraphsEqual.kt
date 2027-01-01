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
    var first = left
    var second = right
    var work: ArrayDeque<Pair<N, N>>? = null
    var seen: HashSet<IdentityNodePair>? = null
    while (true) {
        if (first !== second && (seen == null || seen.add(IdentityNodePair(first, second)))) {
            if (!sameNode(first, second)) return false
            val firstOperands = children(first)
            val secondOperands = children(second)
            if (firstOperands.size != secondOperands.size) return false
            if (work == null) {
                if (firstOperands.isEmpty()) return true
                // A back edge to the root must not repeat its callbacks.
                seen = HashSet()
                seen.add(IdentityNodePair(first, second))
                work = ArrayDeque()
            }
            for (index in firstOperands.indices) work.addLast(firstOperands[index] to secondOperands[index])
        }
        val next = work?.removeLastOrNull() ?: return true
        first = next.first
        second = next.second
    }
}

@PublishedApi
internal class IdentityNodePair(private val first: Any, private val second: Any) {
    override fun hashCode(): Int = 31 * identityHash(first) + identityHash(second)

    override fun equals(other: Any?): Boolean =
        other is IdentityNodePair && first === other.first && second === other.second
}
