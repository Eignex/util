package com.eignex.util.concurrent

import kotlin.coroutines.cancellation.CancellationException

/**
 * Synchronous fork/join on the calling thread and at most [parallelism] minus one owned helpers.
 * Only the body and its descendants may submit work. A failure cancels the entire scope. Running
 * children must poll [ExecutionScope.isCancelled] if they need to stop early. All are joined before
 * the first failure is rethrown, even if the body catches it. Available on JVM and Native.
 */
fun <T> executionScope(parallelism: Int, body: (ExecutionScope) -> T): T {
    require(parallelism > 0)
    return ExecutionScope(parallelism).run(body)
}

/** A fixed set of lanes shared by all nested calls to [forkJoin]. */
class ExecutionScope internal constructor(
    /** Maximum simultaneous lanes, including the caller. */
    val parallelism: Int,
) {
    private class Lane {
        var current: Batch? = null
    }

    private class Batch(val size: Int, val action: (Int) -> Unit, val parent: Batch?) {
        // Index zero belongs to the submitter before helpers can see this batch.
        var next = 1
        var active = 1

        fun descendsFrom(ancestor: Batch): Boolean {
            var cursor = parent
            while (cursor != null) {
                if (cursor === ancestor) return true
                cursor = cursor.parent
            }
            return false
        }
    }

    private val monitor = if (parallelism > 1) ScopeMonitor() else null
    private val ready = ArrayDeque<Batch>()
    private val lanes = mutableMapOf(currentLane() to Lane())
    private val failure = AtomicCells.newReference<Throwable?>(null)
    private var closed = false
    private var waiters = 0

    /** True after cancellation or the first failure, including while siblings are joining. */
    val isCancelled: Boolean get() = failure.load() != null

    /** Skip pending work and propagate cancellation after running children finish. */
    fun cancel() {
        if (failure.compareAndSet(null, CancellationException("Execution scope cancelled"))) {
            guarded { wakeAll() }
        }
    }

    /**
     * Run [action] once per index in 0 until [count], joining every started child before returning.
     * The caller runs index zero. With one lane, indexes run in order. A joining lane takes
     * unclaimed children itself, so a nested join needs no spare thread.
     */
    fun forkJoin(count: Int, action: (Int) -> Unit) {
        require(count >= 0)
        val lane = guarded {
            checkNotNull(lanes[currentLane()]) { "Only active scope lanes may submit work" }
        }
        if (count > 0) {
            val batch = Batch(count, action, lane.current)
            if (count > 1) {
                guarded {
                    ready.addLast(batch)
                    wakeAll()
                }
            }
            execute(lane, batch, 0)
            join(lane, batch)
        }
        failure.load()?.let { throw it }
    }

    private fun join(lane: Lane, batch: Batch) {
        while (true) {
            var selected = batch
            val index = guarded {
                claimForJoin(batch) { selected = it }
            }
            if (index < 0) return
            execute(lane, selected, index)
        }
    }

    private inline fun claimForJoin(batch: Batch, select: (Batch) -> Unit): Int {
        while (true) {
            when {
                !isCancelled && batch.next < batch.size -> return claim(batch)
                batch.active == 0 -> {
                    if (batch.next < batch.size) ready.remove(batch)
                    return -1
                }
                isCancelled -> await()
                else -> {
                    // Entering an ancestor or an unrelated sibling here can invert a dependency.
                    val descendant = ready.lastOrNull { it.descendsFrom(batch) }
                    if (descendant != null) {
                        select(descendant)
                        return claim(descendant)
                    }
                    await()
                }
            }
        }
    }

    private fun claim(batch: Batch): Int {
        batch.active++
        val index = batch.next++
        if (batch.next == batch.size) ready.remove(batch)
        return index
    }

    private fun help() {
        val lane = Lane()
        if (!registerLane(lane)) return
        while (true) {
            var batch: Batch? = null
            val index = guarded {
                claimForHelp { batch = it }
            }
            if (index < 0) return
            execute(lane, checkNotNull(batch), index)
        }
    }

    private fun registerLane(lane: Lane): Boolean = guarded {
        if (closed || isCancelled) return@guarded false
        lanes[currentLane()] = lane
        true
    }

    private inline fun claimForHelp(select: (Batch) -> Unit): Int {
        while (true) {
            if (closed || isCancelled) return -1
            val next = ready.firstOrNull()
            if (next != null) {
                select(next)
                return claim(next)
            }
            await()
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun execute(lane: Lane, batch: Batch, index: Int) {
        val previous = lane.current
        lane.current = batch
        var failed = false
        try {
            if (!isCancelled) batch.action(index)
        } catch (caught: Throwable) {
            failed = failure.compareAndSet(null, caught)
        } finally {
            lane.current = previous
            guarded {
                batch.active--
                if (batch.active == 0 || failed) wakeAll()
            }
        }
    }

    internal fun <T> run(body: (ExecutionScope) -> T): T {
        val helpers = ArrayList<ScopeLane>(parallelism - 1)
        val result = runCatching {
            repeat(parallelism - 1) { helpers.add(ScopeLane(::help)) }
            body(this)
        }
        result.exceptionOrNull()?.let { failure.compareAndSet(null, it) }
        guarded {
            closed = true
            lanes.clear()
            wakeAll()
        }
        for (helper in helpers) {
            runCatching { helper.join() }.onFailure { failure.compareAndSet(null, it) }
        }
        failure.load()?.let { throw it }
        return result.getOrThrow()
    }

    private inline fun <R> guarded(block: () -> R): R {
        val lock = monitor ?: return block()
        lock.enter()
        try {
            return block()
        } finally {
            lock.exit()
        }
    }

    private fun await() {
        val lock = checkNotNull(monitor)
        waiters++
        try {
            lock.await()
        } finally {
            waiters--
        }
    }

    private fun wakeAll() {
        if (waiters > 0) monitor?.signalAll()
    }
}

internal expect class ScopeLane(action: () -> Unit) {
    fun join()
}

internal expect class ScopeMonitor() {
    fun enter()
    fun exit()
    fun await()
    fun signalAll()
}

internal expect fun currentLane(): Any
