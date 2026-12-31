package com.eignex.util.collections.cooperative

/**
 * Cooperative radix trie mapping non-negative [Int] keys to non-null values [V], supporting O(32)
 * bounded lookup, ordered ceiling queries, and O(1) funded slot removal that releases memory
 * proportionally when entries are deleted without stop-the-world rehashes.
 */
class MutableIntObjectIndex<V : Any> {
    /** Handle to a live key-value entry returned by [getOrPutSlot] and [firstAtOrAfter]. */
    sealed interface Slot<V : Any> {
        /** Non-negative key stored in this entry. */
        val key: Int

        /** Value currently associated with [key]. */
        val value: V
    }

    private sealed class Node<V : Any>(var parent: Branch<V>? = null)

    private class Leaf<V : Any>(
        override val key: Int,
        override var value: V,
        val owner: MutableIntObjectIndex<V>,
    ) : Node<V>(), Slot<V>

    private class Branch<V : Any>(
        val mask: Int,
        val prefix: Int,
        var zero: Node<V>,
        var one: Node<V>,
    ) : Node<V>()

    private var root: Node<V>? = null

    /** Number of live entries in this index. */
    var size: Int = 0
        private set

    /** Work units charged by the most recent lookup, insertion, or removal. */
    var lastWork: Long = 0L
        private set

    internal val primitiveCapacityBytesInternal: Long get() = 12L + size * 4L + (size - 1).coerceAtLeast(0) * 8L
    internal val referenceCapacityInternal: Long get() = 1L + size * 3L + (size - 1).coerceAtLeast(0) * 3L

    /** Upper bound on the work units required to insert non-negative [key], for callers reserving budget first. */
    fun insertionWork(key: Int): Long {
        require(key >= 0) { "Key must be non-negative: $key" }
        return when (val current = root) {
            null -> 8L
            is Leaf -> 17L
            // Root mask bit b bounds trie branch depth to b + 1, capping descent, upward climb, and split work.
            is Branch -> (Int.SIZE_BITS - current.mask.countLeadingZeroBits()) * 2L + 17L
        }
    }

    /** Return the value mapped to [key], or `null` when [key] is negative or absent. */
    operator fun get(key: Int): V? {
        lastWork = 0L
        return closest(key)?.takeIf { it.key == key }?.value
    }

    /**
     * Look up [key], invoking [visit] with `1L` for each trie node visited before exposing the value.
     * Callbacks must not mutate this index.
     */
    fun lookup(key: Int, visit: (Long) -> Unit): V? {
        lastWork = 0L
        return closest(key, visit)?.takeIf { it.key == key }?.value
    }

    /** Associate non-negative [key] with [value] and return the work units consumed. */
    fun put(key: Int, value: V): Long {
        require(key >= 0) { "Key must be non-negative: $key" }
        lastWork = 0L
        val found = closest(key)
        if (found?.key == key) {
            found.value = value
            lastWork++
        } else {
            insert(key, value, found)
        }
        return lastWork
    }

    /**
     * Return the value mapped to non-negative [key], inserting [default] when absent.
     * Callbacks must not mutate this index.
     */
    fun getOrPut(key: Int, default: () -> V): V = getOrPutSlot(key, default).value

    /**
     * Return the [Slot] mapped to non-negative [key], inserting [default] when absent.
     * Callbacks must not mutate this index.
     */
    fun getOrPutSlot(key: Int, default: () -> V): Slot<V> {
        require(key >= 0) { "Key must be non-negative: $key" }
        lastWork = 0L
        val found = closest(key)
        if (found?.key == key) return found
        return insert(key, default(), found)
    }

    private fun insert(key: Int, value: V, representative: Leaf<V>?): Leaf<V> {
        val leaf = Leaf(key, value, this)
        if (representative == null) {
            root = leaf
            size++
            lastWork += 8L
            return leaf
        }
        val mask = 1 shl (31 - (key xor representative.key).countLeadingZeroBits())
        var node: Node<V> = representative
        var parent = node.parent
        while (parent != null && parent.mask < mask) {
            lastWork++
            node = parent
            parent = parent.parent
        }
        val prefix = key and (mask or (mask - 1)).inv()
        val branch = if (key and mask == 0) {
            Branch(mask, prefix, leaf, node)
        } else {
            Branch(mask, prefix, node, leaf)
        }
        branch.parent = parent
        node.parent = branch
        leaf.parent = branch
        replace(parent, node, branch)
        size++
        lastWork += 16L
        return leaf
    }

    /**
     * Return the live [Slot] with the smallest key at or above [key], or `null` when none exists.
     * Invokes [visit] with `1L` for each trie node examined. Callbacks must not mutate this index.
     */
    fun firstAtOrAfter(key: Long, visit: (Long) -> Unit): Slot<V>? {
        if (key > Int.MAX_VALUE) return null
        val target = if (key < 0L) 0 else key.toInt()
        return ceiling(root, target, visit)
    }

    /**
     * Remove a live [slot] belonging to this index after reserving work through [fund] and confirming
     * via [ready]. Returns `false` without invoking [fund] or [ready] if [slot] is retired or foreign.
     * Neither callback may mutate this index.
     */
    fun remove(slot: Slot<V>, fund: (Long) -> Unit, ready: () -> Unit): Boolean {
        val leaf = slot as? Leaf<V> ?: return false
        if (leaf.owner !== this || (leaf.parent == null && root !== leaf)) return false
        fund(12L)
        ready()
        val parent = leaf.parent
        if (parent == null) {
            root = null
        } else {
            val sibling = if (parent.zero === leaf) parent.one else parent.zero
            val grandparent = parent.parent
            replace(grandparent, parent, sibling)
            sibling.parent = grandparent
            parent.parent = null
        }
        leaf.parent = null
        size--
        lastWork = 12L
        return true
    }

    /**
     * Visit every entry in ascending key order, charging [visit] with `1L` per trie node traversed.
     * Callbacks must not mutate this index.
     */
    fun forEach(visit: (Long) -> Unit = {}, action: (Int, V) -> Unit) {
        walk(root, visit, action)
    }

    private inline fun closest(key: Int, visit: (Long) -> Unit = {}): Leaf<V>? {
        if (key < 0) return null
        var node = root
        while (node != null) {
            visit(1L)
            lastWork++
            when (node) {
                is Leaf -> return node
                is Branch -> node = child(node, key)
            }
        }
        return null
    }

    private fun replace(parent: Branch<V>?, previous: Node<V>, next: Node<V>) {
        when {
            parent == null -> root = next
            parent.zero === previous -> parent.zero = next
            else -> {
                check(parent.one === previous)
                parent.one = next
            }
        }
    }

    private fun child(branch: Branch<V>, key: Int): Node<V> =
        if (key and branch.mask == 0) branch.zero else branch.one

    private fun minimum(start: Node<V>, visit: (Long) -> Unit): Leaf<V> {
        var node = start
        while (node is Branch) {
            visit(1L)
            node = node.zero
        }
        visit(1L)
        return node as Leaf<V>
    }

    private fun ceiling(node: Node<V>?, key: Int, visit: (Long) -> Unit): Leaf<V>? {
        if (node == null) return null
        visit(1L)
        return when (node) {
            is Leaf -> node.takeIf { it.key >= key }
            is Branch -> when {
                key > (node.prefix or node.mask or (node.mask - 1)) -> null
                key <= node.prefix -> minimum(node, visit)
                key and node.mask != 0 -> ceiling(node.one, key, visit)
                else -> ceiling(node.zero, key, visit) ?: minimum(node.one, visit)
            }
        }
    }

    private fun walk(node: Node<V>?, visit: (Long) -> Unit, action: (Int, V) -> Unit) {
        if (node == null) return
        visit(1L)
        when (node) {
            is Leaf -> action(node.key, node.value)
            is Branch -> {
                walk(node.zero, visit, action)
                walk(node.one, visit, action)
            }
        }
    }
}
