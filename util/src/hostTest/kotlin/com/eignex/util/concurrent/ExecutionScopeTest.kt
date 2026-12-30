@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction", "FunctionNaming")

package com.eignex.util.concurrent

import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class ExecutionScopeTest {
    @Test
    fun `one lane visits nested children inline in order`() {
        val visits = mutableListOf<Int>()
        executionScope(1) { scope ->
            scope.forkJoin(3) { parent ->
                scope.forkJoin(2) { visits.add(parent * 2 + it) }
                visits.add(-1)
            }
        }
        assertEquals(listOf(0, 1, -1, 2, 3, -1, 4, 5, -1), visits)
    }

    @Test
    fun `every occupied lane can fork and join without spare workers`() {
        val arrived = AtomicCells.newLong()
        val visits = AtomicCells.newLongArray(12)
        val start = TimeSource.Monotonic.markNow()
        executionScope(3) { scope ->
            scope.forkJoin(3) { parent ->
                arrived.add(1)
                while (arrived.load() < 3) check(start.elapsedNow() < 5.seconds)
                scope.forkJoin(4) { visits.add(parent * 4 + it, 1) }
            }
        }
        assertTrue((0 until visits.size).all { visits.load(it) == 1L })
    }

    @Test
    fun `a caller waiting for the last parent helps its nested children`() {
        executionScope(2) { scope -> checkDescendantHelp(scope) }
    }

    @Test
    fun `a nested join helps its descendants`() {
        executionScope(2) { scope -> scope.forkJoin(1) { checkDescendantHelp(scope) } }
    }

    private fun checkDescendantHelp(scope: ExecutionScope) {
        val started = AtomicCells.newLong()
        val helped = AtomicCells.newLong()
        val start = TimeSource.Monotonic.markNow()
        scope.forkJoin(2) { parent ->
            if (parent == 0) {
                while (started.load() == 0L) check(start.elapsedNow() < 5.seconds)
            } else {
                started.store(1)
                scope.forkJoin(2) { child ->
                    if (child == 0) {
                        while (helped.load() == 0L) check(start.elapsedNow() < 5.seconds)
                    } else {
                        helped.store(1)
                    }
                }
            }
        }
        assertEquals(1L, helped.load())
    }

    @Test
    fun `nested failure cancels siblings and joins their cleanup before escaping`() {
        val failure = IllegalArgumentException("nested child failed")
        val entered = AtomicCells.newLong()
        val cleaned = AtomicCells.newLong()
        val start = TimeSource.Monotonic.markNow()
        val observed = assertFailsWith<IllegalArgumentException> {
            executionScope(2) { scope ->
                scope.forkJoin(2) { index ->
                    if (index == 0) {
                        while (entered.load() == 0L) check(start.elapsedNow() < 5.seconds)
                        scope.forkJoin(1) { throw failure }
                    } else {
                        try {
                            entered.store(1)
                            while (!scope.isCancelled) check(start.elapsedNow() < 5.seconds)
                        } finally {
                            cleaned.store(1)
                        }
                    }
                }
            }
        }
        assertSame(failure, observed)
        assertEquals(1L, cleaned.load())
    }

    @Test
    fun `cancellation skips queued work even when caught by the body`() {
        val visits = mutableListOf<Int>()
        assertFailsWith<CancellationException> {
            executionScope(1) { scope ->
                runCatching {
                    scope.forkJoin(3) {
                        visits.add(it)
                        scope.cancel()
                    }
                }
            }
        }
        assertEquals(listOf(0), visits)
    }

    @Test
    fun `repeated batches wake idle helpers without losing work`() {
        val rounds = 64
        val width = 6
        val counts = AtomicCells.newLongArray(rounds * width)
        executionScope(3) { scope ->
            repeat(rounds) { round ->
                scope.forkJoin(width) { index -> counts.add(round * width + index, 1) }
            }
        }
        assertTrue((0 until counts.size).all { counts.load(it) == 1L })
    }

    @Test
    fun `cancellation wakes idle helpers and post-exit cancel is safe`() {
        var retained: ExecutionScope? = null
        assertFailsWith<CancellationException> {
            executionScope(3) { scope ->
                retained = scope
                scope.forkJoin(3) { }
                scope.cancel()
            }
        }
        checkNotNull(retained).cancel()
    }
}
