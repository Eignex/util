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
    private class Batch(val size: Int, val action: (Int) -> Unit) {
        var next = 0
        var active = 0
    }

    private val lock = Mutex(parallelism > 1)
    private val ready = ArrayDeque<Batch>()
    private val lanes = mutableSetOf(currentLane())
    private val failure = AtomicCells.newReference<Throwable?>(null)
    private var closed = false
    private var outermost: Batch? = null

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
        val batch = Batch(count, action)
        lock.guarded {
            check(!closed && currentLane() in lanes) { "Only active scope lanes may submit work" }
            if (outermost == null) outermost = batch
            if (count > 0) {
                batch.next = 1
                batch.active = 1
                if (count > 1) ready.addLast(batch)
            }
        }
        if (count > 0) execute(batch, 0)
        while (true) {
            var selected = batch
            val index = lock.guarded {
                when {
                    !isCancelled && batch.next < count -> claim(batch)
                    batch.active == 0 -> {
                        if (batch.next < count) ready.remove(batch)
                        if (outermost === batch) outermost = null
                        break
                    }
                    // If the caller finishes its own lane first, it can now help any
                    // descendant. Inner joins never recurse into pending parents or siblings.
                    !isCancelled && outermost === batch && ready.isNotEmpty() -> {
                        selected = ready.last()
                        claim(selected)
                    }
                    else -> -1
                }
            }
            if (index >= 0) execute(selected, index) else idleLane()
        }
        failure.load()?.let { throw it }
    }

    private fun claim(batch: Batch): Int {
        batch.active++
        val index = batch.next++
        if (batch.next == batch.size) ready.remove(batch)
        return index
    }

    private fun help() {
        lock.guarded { lanes.add(currentLane()) }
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
            if (batch == null) idleLane() else execute(batch, index)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun execute(batch: Batch, index: Int) {
        try {
            if (!isCancelled) batch.action(index)
        } catch (caught: Throwable) {
            failure.compareAndSet(null, caught)
        } finally {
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
