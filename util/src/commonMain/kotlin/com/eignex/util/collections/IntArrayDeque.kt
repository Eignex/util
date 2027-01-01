package com.eignex.util.collections

/**
 * Primitive Int deque backed by a growing power-of-two ring buffer. End operations
 * are amortized O(1); [removeFirstOr] returns a caller-provided sentinel when empty.
 * Not thread-safe.
 */
class IntArrayDeque(initialCapacity: Int = 8) : IntIndexedCollection {

    private var buf: IntArray = IntArray(nextPow2(maxOf(initialCapacity, 1)))

    private var head: Int = 0
    private var count: Int = 0

    internal val primitiveCapacityBytesInternal: Long get() = buf.size.toLong() * Int.SIZE_BYTES

    override val size: Int get() = count

    override fun isEmpty(): Boolean = count == 0

    /** Whether there is at least one live element. */
    fun isNotEmpty(): Boolean = count != 0

    /** Return the element at [index]. The index must be within the live elements. */
    override operator fun get(index: Int): Int = buf[slot(index)]

    /** Replace the element at [index] without changing the size. The index must be within the live elements. */
    operator fun set(index: Int, value: Int) {
        buf[slot(index)] = value
    }

    private fun slot(index: Int): Int {
        require(index in 0 until count)
        return (head + index) and (buf.size - 1)
    }

    /** Remove [index], shifting the shorter side toward the gap, and return the removed value. */
    fun removeAt(index: Int): Int {
        val value = get(index)
        val mask = buf.size - 1
        if (index < count / 2) {
            if (index < BULK_SHIFT) {
                for (i in index downTo 1) buf[(head + i) and mask] = buf[(head + i - 1) and mask]
            } else {
                shiftPrefixRight((head + index) and mask)
            }
            head = (head + 1) and mask
        } else if (count - 1 - index < BULK_SHIFT) {
            for (i in index until count - 1) buf[(head + i) and mask] = buf[(head + i + 1) and mask]
        } else {
            shiftSuffixLeft((head + index) and mask, (head + count - 1) and mask)
        }
        count--
        return value
    }

    // Move the span nearest the gap first, then carry one element across the ring boundary.
    private fun shiftPrefixRight(gap: Int) {
        if (gap < head) {
            buf.copyInto(buf, 1, 0, gap)
            buf[0] = buf.last()
            buf.copyInto(buf, head + 1, head, buf.lastIndex)
        } else {
            buf.copyInto(buf, head + 1, head, gap)
        }
    }

    private fun shiftSuffixLeft(gap: Int, last: Int) {
        if (gap > last) {
            buf.copyInto(buf, gap, gap + 1, buf.size)
            buf[buf.lastIndex] = buf[0]
            buf.copyInto(buf, 0, 1, last + 1)
        } else {
            buf.copyInto(buf, gap, gap + 1, last + 1)
        }
    }

    /** Append [value] to the back of the deque. */
    fun addLast(value: Int) {
        if (count == buf.size) grow()
        buf[(head + count) and (buf.size - 1)] = value
        count++
    }

    /** Prepend [value] to the front of the deque. */
    fun addFirst(value: Int) {
        if (count == buf.size) grow()
        head = (head - 1) and (buf.size - 1)
        buf[head] = value
        count++
    }

    /** Pop the front element. Throws [NoSuchElementException] on an empty deque. */
    fun removeFirst(): Int {
        if (count == 0) throw NoSuchElementException("IntArrayDeque is empty")
        val v = buf[head]
        head = (head + 1) and (buf.size - 1)
        count--
        return v
    }

    /** Pop the back element. Throws [NoSuchElementException] on an empty deque. */
    fun removeLast(): Int {
        if (count == 0) throw NoSuchElementException("IntArrayDeque is empty")
        count--
        return buf[(head + count) and (buf.size - 1)]
    }

    /** Pop the front element, or return [sentinel] if empty. */
    fun removeFirstOr(sentinel: Int): Int {
        if (count == 0) return sentinel
        val v = buf[head]
        head = (head + 1) and (buf.size - 1)
        count--
        return v
    }

    /** Remove all live elements while retaining the allocated storage. */
    fun clear() {
        head = 0
        count = 0
    }

    override fun toIntArray(): IntArray = IntArray(count).also { copyElementsInto(it) }

    private fun copyElementsInto(destination: IntArray) {
        val first = minOf(count, buf.size - head)
        buf.copyInto(destination, 0, head, head + first)
        if (first < count) buf.copyInto(destination, first, 0, count - first)
    }

    private fun grow() {
        check(buf.size < MAX_CAPACITY) { "Deque capacity exceeds the supported range" }
        val newCap = buf.size * 2
        val newBuf = IntArray(newCap)
        copyElementsInto(newBuf)
        buf = newBuf
        head = 0
    }

    private companion object {
        // Avoid setting up one or two bulk copies for a handful of elements.
        const val BULK_SHIFT = 8
        const val MAX_CAPACITY = 1 shl 30

        fun nextPow2(n: Int): Int {
            require(n <= MAX_CAPACITY) { "Initial capacity exceeds the supported deque range" }
            var p = 1
            while (p < n) p = p shl 1
            return p
        }
    }
}
