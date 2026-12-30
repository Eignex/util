@file:Suppress("MatchingDeclarationName", "Filename")

package com.eignex.util.concurrent

import java.util.concurrent.locks.ReentrantLock

internal actual class ScopeMonitor actual constructor() {
    private val lock = ReentrantLock()
    private val condition = lock.newCondition()

    actual fun enter() {
        assert(!lock.isHeldByCurrentThread) {
            "this thread already holds this lock; ScopeMonitor is not reentrant"
        }
        lock.lock()
    }

    actual fun exit() = lock.unlock()

    actual fun await() {
        assert(lock.isHeldByCurrentThread) { "ScopeMonitor.await requires holding the lock" }
        condition.awaitUninterruptibly()
    }

    actual fun signalAll() {
        assert(lock.isHeldByCurrentThread) { "ScopeMonitor.signalAll requires holding the lock" }
        condition.signalAll()
    }
}
