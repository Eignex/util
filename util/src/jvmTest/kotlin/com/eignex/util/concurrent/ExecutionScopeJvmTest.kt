@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction", "FunctionNaming")

package com.eignex.util.concurrent

import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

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
}
