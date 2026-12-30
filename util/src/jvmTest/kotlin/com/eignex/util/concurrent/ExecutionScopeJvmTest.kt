@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction", "FunctionNaming")

package com.eignex.util.concurrent

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class ExecutionScopeJvmTest {
    @Test
    fun `one lane stays on the caller`() {
        val caller = Thread.currentThread()
        executionScope(1) { scope ->
            scope.forkJoin(3) { assertTrue(Thread.currentThread() === caller) }
        }
    }

    @Test
    fun `a reference handed to an outside thread cannot admit another lane`() {
        executionScope(2) { scope ->
            var result: Throwable? = null
            val outsider = Thread {
                result = runCatching { scope.forkJoin(1) { } }.exceptionOrNull()
            }
            outsider.start()
            outsider.join()
            assertIs<IllegalStateException>(result)
        }
    }

    @Test
    fun `nested calls reuse a bounded set of threads and release them at exit`() {
        val caller = Thread.currentThread()
        val callers = ConcurrentHashMap.newKeySet<Thread>()
        executionScope(3) { scope ->
            scope.forkJoin(8) { parent ->
                if (parent == 0) assertTrue(Thread.currentThread() === caller)
                val owner = Thread.currentThread()
                scope.forkJoin(8) { child ->
                    if (child == 0) assertTrue(Thread.currentThread() === owner)
                    callers.add(Thread.currentThread())
                }
            }
        }
        assertTrue(callers.size <= 3)
        assertEquals(emptyList(), callers.filter { it !== Thread.currentThread() && it.isAlive })
    }

    @Test
    fun `idle helpers park in waiting state until new work arrives`() {
        val start = TimeSource.Monotonic.markNow()
        val helper = AtomicReference<Thread?>(null)
        val woke = AtomicCells.newLong()
        executionScope(2) { scope ->
            scope.forkJoin(2) { index ->
                if (index == 0) {
                    while (helper.get() == null) check(start.elapsedNow() < 5.seconds)
                } else {
                    helper.set(Thread.currentThread())
                }
            }
            val worker = checkNotNull(helper.get())
            while (worker.state != Thread.State.WAITING) {
                check(start.elapsedNow() < 5.seconds) { "expected WAITING, was ${worker.state}" }
                Thread.yield()
            }
            scope.forkJoin(2) { index ->
                if (index == 0) {
                    while (woke.load() == 0L) check(start.elapsedNow() < 5.seconds)
                } else {
                    assertTrue(Thread.currentThread() === worker)
                    woke.store(1)
                }
            }
        }
        assertEquals(1L, woke.load())
    }

    @Test
    fun `interrupted caller joins running children and preserves its interrupt flag`() {
        val caller = Thread.currentThread()
        val start = TimeSource.Monotonic.markNow()
        val started = AtomicCells.newLong()
        val finished = AtomicCells.newLong()
        executionScope(2) { scope ->
            scope.forkJoin(2) { index ->
                if (index == 0) {
                    while (started.load() == 0L) check(start.elapsedNow() < 5.seconds)
                } else {
                    started.store(1)
                    while (caller.state != Thread.State.WAITING) {
                        check(start.elapsedNow() < 5.seconds) { "expected WAITING, was ${caller.state}" }
                        Thread.yield()
                    }
                    caller.interrupt()
                    finished.store(1)
                }
            }
            val wasInterrupted = Thread.interrupted()
            assertEquals(1L, finished.load())
            assertTrue(wasInterrupted)
        }
    }
}
