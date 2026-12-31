package com.eignex.util.consumer

import com.eignex.util.arrays.partitionPoint
import com.eignex.util.arrays.stableMergeSort
import com.eignex.util.collections.BitSet
import com.eignex.util.collections.Bits
import com.eignex.util.collections.BlockedIntSpanMap
import com.eignex.util.collections.CompactIntList
import com.eignex.util.collections.ContiguousColumnPromotion
import com.eignex.util.collections.CountBuckets
import com.eignex.util.collections.DynamicBits
import com.eignex.util.collections.GenerationMarks
import com.eignex.util.collections.IntArrayList
import com.eignex.util.collections.IntHashSet
import com.eignex.util.collections.IntIndexedCollection
import com.eignex.util.collections.IntIntLookup
import com.eignex.util.collections.IntIntMap
import com.eignex.util.collections.LongArrayList
import com.eignex.util.collections.MutableIntIntMap
import com.eignex.util.collections.MutableIntObjectMap
import com.eignex.util.collections.MutableLongIntMap
import com.eignex.util.collections.PagedByteColumn
import com.eignex.util.collections.PagedIntColumn
import com.eignex.util.collections.cooperative.MutableIntObjectIndex
import com.eignex.util.collections.cooperative.MutableLongIntIndex
import com.eignex.util.collections.cooperative.prepareIntSwapSet
import com.eignex.util.collections.heapInsert
import com.eignex.util.collections.heapRemoveLeast
import com.eignex.util.collections.heapSort
import com.eignex.util.collections.mergeIntervals
import com.eignex.util.collections.siftHeapDown
import com.eignex.util.collections.siftHeapUp
import com.eignex.util.collections.sortedKeys
import com.eignex.util.collections.storage.PackedBits
import com.eignex.util.collections.storage.borrowBackingArray
import com.eignex.util.collections.storage.forEachSlot
import com.eignex.util.collections.storage.forEachValueSlot
import com.eignex.util.collections.storage.primitiveCapacityBytes
import com.eignex.util.collections.storage.referenceCapacity
import com.eignex.util.collections.storage.wordCount
import com.eignex.util.collections.toSortedIntArray
import com.eignex.util.concurrent.AdderCounters
import com.eignex.util.concurrent.AtomicCells
import com.eignex.util.concurrent.Mutex
import com.eignex.util.concurrent.guarded
import com.eignex.util.concurrent.parallelRun
import com.eignex.util.graph.MinCostAssignment
import com.eignex.util.graph.StrongComponentScratch
import com.eignex.util.graph.foldGraph
import com.eignex.util.graph.foldTree
import com.eignex.util.graph.graphsEqual
import com.eignex.util.graph.labelStrongComponents
import com.eignex.util.graph.walkStrongComponents
import com.eignex.util.hash.Sha256
import com.eignex.util.io.CharReader
import com.eignex.util.io.CharSource
import com.eignex.util.io.StringCharSource
import com.eignex.util.io.openTextFile
import com.eignex.util.io.readText
import com.eignex.util.io.useSource
import com.eignex.util.linalg.SparseSlices
import com.eignex.util.linalg.euclideanNorm
import com.eignex.util.numbers.*
import com.eignex.util.process.exitProcess
import com.eignex.util.process.flushStandardOutput
import com.eignex.util.process.printErrorLine
import com.eignex.util.process.processProperty
import com.eignex.util.runtime.diagnostics.HeapSample
import com.eignex.util.runtime.diagnostics.compilationTimeMillis
import com.eignex.util.runtime.diagnostics.sampleHeap
import com.eignex.util.runtime.diagnostics.startHeapPeakSampler
import com.eignex.util.runtime.identityHash

internal class CommonConsumer {
    private val lock = Mutex()
    private val counter = AdderCounters.newLong()
    private val first = AtomicCells.newReference<Any?>(null)

    fun firstStoredKey(): Int {
        val set = IntHashSet().apply { add(42) }
        set.forEachSlot { occupied, key -> if (occupied) return key }
        return -1
    }

    fun inspectStorage(): Long {
        val list = IntArrayList(1).apply { add(3) }
        list.borrowBackingArray()[0] = 9
        check(list[0] == 9)
        val map = MutableIntObjectMap<Any?>(0).apply { put(1, null) }
        var slots = 0
        map.forEachValueSlot { slots++ }
        check(slots == map.referenceCapacity)
        val prepared = checkNotNull(prepareIntSwapSet(4, 2).last())
        check(prepared.add(3))
        return list.primitiveCapacityBytes + map.primitiveCapacityBytes
    }

    fun insertSignature(map: MutableLongIntMap, key: Long, id: Int): Int {
        return map.putIfAbsent(key, id) { return -1 }
    }

    fun sortedElements(): IntArray {
        val values = intArrayOf(3, 1, 3)
        val collection = object : IntIndexedCollection {
            override val size: Int = values.size
            override fun get(index: Int): Int = values[index]
        }
        return collection.toSortedIntArray()
    }

    fun dynamicHeader(): BooleanArray {
        val dynamic = DynamicBits()
        val start = dynamic.reserve(130)
        dynamic[start + 64] = true
        val fixed: BitSet = Bits(130)
        fixed.copyFrom(dynamic)
        check(fixed.toIntArray().contentEquals(intArrayOf(64)))
        fixed.clearRange(0, 65)
        fixed.setRange(129, 130)
        dynamic.copyFrom(fixed)
        return dynamic.toBooleanArray()
    }

    fun firstDynamicFlag(): Int {
        val bits = DynamicBits().apply {
            ensureCapacity(130)
            set(64)
        }
        check(!bits.getOrFalse(200))
        check(bits.wordCount == 3)
        val raw = LongArray(4)
        check(PackedBits.fillRangeCount(raw, 10, 140) == 130)
        bits.forEachSet { return it }
        bits.release()
        return -1
    }

    fun exerciseSpecializedContainers(): Int {
        val selected = CompactIntList.select(6) { it % 2 == 0 }
        var sum = 0
        selected.forEachValue { sum += it }
        val spans = BlockedIntSpanMap().apply { putRange(10, 4, 3) }
        val promotion = ContiguousColumnPromotion(1024) { true }
        val ints = PagedIntColumn(4, -1, promotion).apply { set(0, 7) }
        val bytes = PagedByteColumn(4, promotion).apply { set(0, 2) }
        val marks = GenerationMarks(4).apply { add(1) }
        val buckets = CountBuckets(4).apply { move(2, 1) }
        val lo = LongArrayList().apply {
            add(1L)
            add(3L)
        }
        val hi = LongArrayList().apply {
            add(2L)
            add(5L)
        }
        val union = mergeIntervals(lo, hi)
        val trie = MutableIntObjectIndex<String>().apply { put(5, "ok") }
        val avl = MutableLongIntIndex().apply { put(9L, 4) }
        check(marks.contains(1) && buckets.first(1) == 2 && union.covers(1L, 5L))
        check(trie.primitiveCapacityBytes > 0L && avl.referenceCapacity > 0L)
        return sum + spans[12] + ints[0] + bytes[0].toInt() + avl.getOrDefault(9L, 0)
    }

    fun exerciseGenericAlgorithms(): Int {
        val adj = Array(2) { IntArrayList() }
        adj[0].add(1)
        adj[1].add(0)
        val scc = IntArray(2)
        val scratch = StrongComponentScratch(2)
        val sccCount = labelStrongComponents(adj, 2, scratch, scc) { it }
        var walked = 0
        walkStrongComponents(2, scratch, first = { -1 }, next = { _, _ -> -1 }, target = { _, _ -> -1 }) { _, _, _, _ ->
            walked++
        }
        check(walked == 2)
        val assign = MinCostAssignment(1, 1).apply { addOption(0, 0, 5L) }.solve()
        val leaf = listOf("a")
        val folded = foldGraph(leaf, {}, { emptyList() }) { _, _ -> 1 }
        val tree = foldTree(leaf, {}, { emptyList() }) { _, _ -> 2 }
        check(graphsEqual(leaf, listOf("a"), { emptyList() }) { a, b -> a == b })
        val digest = Sha256().apply { updateString("abc") }.digestHex()
        check(digest.length == 64)
        val norm = euclideanNorm(2) { if (it == 0) 3.0 else 4.0 }
        check(SparseSlices.nrm2(doubleArrayOf(3.0, 4.0)) == norm)
        val arr = intArrayOf(3, 1, 2)
        heapSort(arr.size, { a, b -> arr[a] > arr[b] }, { a, b -> arr[a] = arr[b].also { arr[b] = arr[a] } })
        siftHeapUp(0, { _, _ -> false }, { _, _ -> })
        siftHeapDown(0, arr.size, { _, _ -> false }, { _, _ -> })
        val heap = IntArray(2)
        heapInsert(heap, 0, 1) { it }
        check(heapRemoveLeast(heap, 1) { it } == 1)
        val sorted = stableMergeSort(intArrayOf(2, 0, 1), IntArray(3), { l, r -> l <= r })
        val part = partitionPoint(0, sorted.size) { sorted[it] < 1 }
        val pow = powerBySquaring(2L, 1L, 3) { a, b -> a * b }
        val luby = LubyIterator().apply {
            advance()
            advance()
        }.value
        return sccCount + assign.cost.toInt() + folded + tree + part + pow.toInt() + luby.toInt()
    }

    fun lookupDefaults(): List<Int> {
        val maps = listOf<IntIntLookup>(
            IntIntMap.build(intArrayOf(3), intArrayOf(0)),
            MutableIntIntMap().apply { put(3, 0) },
        )
        check(maps.all { it.sortedKeys().contentEquals(intArrayOf(3)) })
        return maps.map { it.getOrDefault(7, 42) }
    }

    fun update(value: Long): Long = lock.guarded {
        counter.add(value)
        counter.load()
    }

    fun elect(value: Any): Boolean = first.compareAndSet(null, value)

    fun checkedExpression(a: Long, b: Long): Long {
        val sum = checkedAdd(a, b) { return 11L }
        val difference = checkedSub(a, b) { return 12L }
        return checkedMul(sum, difference) { 13L }
    }

    fun normalizedRemainder(dividend: Long, divisor: Long): Long =
        bigIntOf(dividend).remainderOf(bigIntOf(divisor)).toLongExact()

    fun divideWithRemainder(dividend: Long, divisor: Long): Pair<Long, Long> =
        bigIntOf(dividend).withQuotientAndRemainder(bigIntOf(divisor)) { quotient, remainder ->
            quotient.toLongExact() to remainder.toLongExact()
        }

    fun shiftedNegative(): String = (bigIntOf(-5) shr 1).toString()

    fun arbitraryPrecisionIdentity(): Boolean {
        val number: BigInt = (BIG_ONE shl 80) + bigIntOf(3)
        return parseBigInt(number.toString()) == number && (number - bigIntOf(3)) / BIG_TWO == (BIG_ONE shl 79)
    }

    fun taskResults(): List<Int> = parallelRun(listOf({ 7 }, { 11 }))

    fun hash(value: Any): Int = identityHash(value)

    fun parseFirst(text: String): Int = CharReader(StringCharSource(text)).peek()

    fun readFixture(compressed: Boolean = false): String {
        val path = checkNotNull(processProperty("util.consumer.fixture"))
        val inputPath = if (compressed) path.substringBeforeLast('/') + "/quoted ' input.txt.gz" else path
        return openTextFile(inputPath).useSource { it.readText() }
    }

    val input: (String) -> CharSource = ::openTextFile
    val property: (String) -> String? = ::processProperty
    val errorLine: (String) -> Unit = ::printErrorLine
    val flush: () -> Unit = ::flushStandardOutput
    val terminate: (Int) -> Nothing = ::exitProcess
    val startSampling: () -> Unit = ::startHeapPeakSampler
    val heap: () -> HeapSample? = ::sampleHeap
    val compilationMillis: () -> Long? = ::compilationTimeMillis
}
