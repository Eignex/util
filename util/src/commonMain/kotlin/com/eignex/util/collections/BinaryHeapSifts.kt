package com.eignex.util.collections

/**
 * Sift the entry at [start] upward toward root `0` in an implicit binary heap. [precedes] returns
 * `true` when the entry at its first index belongs strictly nearer the root than the entry at its
 * second; [swap] exchanges two positions; [visit] runs once per level examined.
 */
inline fun siftHeapUp(
    start: Int,
    precedes: (Int, Int) -> Boolean,
    swap: (Int, Int) -> Unit,
    visit: () -> Unit = {},
) {
    require(start >= 0) { "start must be non-negative: $start" }
    var position = start
    while (position > 0) {
        visit()
        val parent = (position - 1) ushr 1
        if (!precedes(position, parent)) break
        swap(position, parent)
        position = parent
    }
}

/**
 * Sift the entry at [start] downward in an implicit binary heap of length [size] rooted at `0`.
 * [precedes] returns `true` when the entry at its first index belongs strictly nearer the root
 * than the entry at its second; [swap] exchanges two positions; [visit] runs once per level examined.
 */
inline fun siftHeapDown(
    start: Int,
    size: Int,
    precedes: (Int, Int) -> Boolean,
    swap: (Int, Int) -> Unit,
    visit: () -> Unit = {},
) {
    require(start >= 0) { "start must be non-negative: $start" }
    require(size >= 0) { "size must be non-negative: $size" }
    val firstLeaf = size ushr 1
    var position = start
    while (true) {
        visit()
        if (position >= firstLeaf) break
        val left = 2 * position + 1
        val right = left + 1
        val child = if (right < size && precedes(right, left)) right else left
        if (!precedes(child, position)) break
        swap(position, child)
        position = child
    }
}

/**
 * Sort positions `0 until size` ascending in place (unstably) using binary heapsort. [follows]
 * returns `true` when the entry at its first index belongs strictly after the entry at its second;
 * [swap] exchanges two positions; [visit] runs once per heap level examined and once per placement.
 */
inline fun heapSort(
    size: Int,
    follows: (Int, Int) -> Boolean,
    swap: (Int, Int) -> Unit,
    visit: () -> Unit = {},
) {
    require(size >= 0) { "size must be non-negative: $size" }
    // One descent for both phases keeps the inlined sift from being emitted twice.
    var root = size ushr 1
    var end = size
    while (end > 1) {
        if (root > 0) {
            root--
        } else {
            visit()
            swap(0, --end)
        }
        siftHeapDown(root, end, follows, swap, visit)
    }
}

/**
 * Insert [id] into an implicit binary min-heap stored in `heap(0 until size)`, ordering entries by
 * `key(entry)` so the smallest key remains at index `0`. The caller increments its tracked size
 * after calling this function.
 */
inline fun heapInsert(heap: IntArray, size: Int, id: Int, key: (Int) -> Int) {
    require(size >= 0 && size < heap.size) { "size $size must be in 0 until ${heap.size}" }
    val inserted = key(id)
    var position = size
    while (position > 0) {
        val parent = (position - 1) ushr 1
        val above = heap[parent]
        if (key(above) <= inserted) break
        heap[position] = above
        position = parent
    }
    heap[position] = id
}

/**
 * Remove and return the minimum-key entry at index `0` from an implicit binary min-heap stored in
 * `heap(0 until size)`, ordering entries by `key(entry)`. The caller decrements its tracked size
 * after calling this function.
 */
inline fun heapRemoveLeast(heap: IntArray, size: Int, key: (Int) -> Int): Int {
    require(size > 0 && size <= heap.size) { "size $size must be in 1..${heap.size}" }
    val least = heap[0]
    val remaining = size - 1
    if (remaining == 0) return least
    val last = heap[remaining]
    val lastKey = key(last)
    val leaves = remaining ushr 1
    var position = 0
    while (position < leaves) {
        var child = 2 * position + 1
        var childKey = key(heap[child])
        if (child + 1 < remaining) {
            val rightKey = key(heap[child + 1])
            if (rightKey < childKey) {
                child++
                childKey = rightKey
            }
        }
        if (lastKey <= childKey) break
        heap[position] = heap[child]
        position = child
    }
    heap[position] = last
    return least
}
