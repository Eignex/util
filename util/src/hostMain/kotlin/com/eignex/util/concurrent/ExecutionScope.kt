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

    private val lock = Mutex(parallelism > 1)
    private val ready = ArrayDeque<Batch>()
    private val lanes = mutableMapOf(currentLane() to Lane())
    private val failure = AtomicCells.newReference<Throwable?>(null)
    private var closed = false

    /** True after cancellation or the first failure, including while siblings are joining. */
    val isCancelled: Boolean get() = failure.load() != null

    /** Skip pending work and propagate cancellation after running children finish. */
    fun cancel() {
        failure.compareAndSet(null, CancellationException("Execution scope cancelled"))
    }

    /**
     * Run [action] once per index in 0 until [count], joining every started child before returning.
     * The caller runs index zero. With one lane, indexes run in order. A joining lane takes
     * unclaimed children itself, so a nested join needs no spare thread.
     */
    fun forkJoin(count: Int, action: (Int) -> Unit) {
        require(count >= 0)
        val lane = lock.guarded {
            checkNotNull(lanes[currentLane()]) { "Only active scope lanes may submit work" }
        }
        if (count > 0) {
            val batch = Batch(count, action, lane.current)
            if (count > 1) lock.guarded { ready.addLast(batch) }
            execute(lane, batch, 0)
            join(lane, batch)
        }
        failure.load()?.let { throw it }
    }

    private fun join(lane: Lane, batch: Batch) {
        while (true) {
            var selected = batch
            val index = lock.guarded {
                when {
                    !isCancelled && batch.next < batch.size -> claim(batch)
                    batch.active == 0 -> {
                        if (batch.next < batch.size) ready.remove(batch)
                        return
                    }
                    isCancelled -> -1
                    else -> {
                        // Entering an ancestor or an unrelated sibling here can invert a dependency.
                        selected = ready.lastOrNull { it.descendsFrom(batch) } ?: return@guarded -1
                        claim(selected)
                    }
                }
            }
            if (index >= 0) execute(lane, selected, index) else idleLane()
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
        lock.guarded {
            if (closed) return
            lanes[currentLane()] = lane
        }
        while (true) {
            val batch: Batch?
            val index: Int
            lock.enter()
            try {
                if (closed || isCancelled) return
                batch = ready.firstOrNull()
                index = if (batch == null) -1 else claim(batch)
            } finally {
                lock.exit()
            }
            if (batch == null) idleLane() else execute(lane, batch, index)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun execute(lane: Lane, batch: Batch, index: Int) {
        val previous = lane.current
        lane.current = batch
        try {
            if (!isCancelled) batch.action(index)
        } catch (caught: Throwable) {
            failure.compareAndSet(null, caught)
        } finally {
            lane.current = previous
            lock.guarded { batch.active-- }
        }
    }

    internal fun <T> run(body: (ExecutionScope) -> T): T {
        val helpers = ArrayList<ScopeLane>(parallelism - 1)
        val result = runCatching {
            repeat(parallelism - 1) { helpers.add(ScopeLane(::help)) }
            body(this)
        }
        result.exceptionOrNull()?.let { failure.compareAndSet(null, it) }
        lock.guarded {
            closed = true
            lanes.clear()
        }
        for (helper in helpers) {
            runCatching { helper.join() }.onFailure { failure.compareAndSet(null, it) }
        }
        failure.load()?.let { throw it }
        return result.getOrThrow()
    }
}

internal expect class ScopeLane(action: () -> Unit) {
    fun join()
}

internal expect fun currentLane(): Any

internal expect fun idleLane()
