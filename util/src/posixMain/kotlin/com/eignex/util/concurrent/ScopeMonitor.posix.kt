@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@file:Suppress("MatchingDeclarationName", "Filename")

package com.eignex.util.concurrent

import kotlinx.cinterop.Arena
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.ptr
import platform.posix.pthread_cond_broadcast
import platform.posix.pthread_cond_destroy
import platform.posix.pthread_cond_init
import platform.posix.pthread_cond_t
import platform.posix.pthread_cond_wait
import platform.posix.pthread_mutex_destroy
import platform.posix.pthread_mutex_init
import platform.posix.pthread_mutex_lock
import platform.posix.pthread_mutex_t
import platform.posix.pthread_mutex_unlock
import platform.posix.pthread_mutexattr_destroy
import platform.posix.pthread_mutexattr_init
import platform.posix.pthread_mutexattr_settype
import platform.posix.pthread_mutexattr_t
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import kotlin.native.ref.createCleaner

internal actual class ScopeMonitor actual constructor() {
    private val state = createState()

    @Suppress("unused")
    private val cleaner = createCleaner(state) { s ->
        pthread_cond_destroy(s.condition)
        pthread_mutex_destroy(s.mutex)
        pthread_mutexattr_destroy(s.attr)
        s.arena.clear()
    }

    actual fun enter() {
        val code = pthread_mutex_lock(state.mutex)
        check(code == 0) { "pthread_mutex_lock failed with $code" }
    }

    actual fun exit() {
        val code = pthread_mutex_unlock(state.mutex)
        check(code == 0) { "pthread_mutex_unlock failed with $code" }
    }

    actual fun await() {
        val code = pthread_cond_wait(state.condition, state.mutex)
        check(code == 0) { "pthread_cond_wait failed with $code" }
    }

    actual fun signalAll() {
        val code = pthread_cond_broadcast(state.condition)
        check(code == 0) { "pthread_cond_broadcast failed with $code" }
    }

    private class State(
        val arena: Arena,
        val mutex: CPointer<pthread_mutex_t>,
        val condition: CPointer<pthread_cond_t>,
        val attr: CPointer<pthread_mutexattr_t>,
    )

    companion object {
        @Suppress("TooGenericExceptionCaught")
        private fun createState(): State {
            val arena = Arena()
            var attrReady = false
            var mutexReady = false
            val attr = arena.alloc<pthread_mutexattr_t>().ptr
            val mutex = arena.alloc<pthread_mutex_t>().ptr
            val condition = arena.alloc<pthread_cond_t>().ptr
            try {
                check(pthread_mutexattr_init(attr) == 0) { "pthread_mutexattr_init failed" }
                attrReady = true
                if (Platform.isDebugBinary) {
                    check(pthread_mutexattr_settype(attr, ERRORCHECK_MUTEX_TYPE) == 0) {
                        "pthread_mutexattr_settype failed"
                    }
                }
                check(pthread_mutex_init(mutex, attr) == 0) { "pthread_mutex_init failed" }
                mutexReady = true
                check(pthread_cond_init(condition, null) == 0) { "pthread_cond_init failed" }
                return State(arena, mutex, condition, attr)
            } catch (failure: Throwable) {
                if (mutexReady) pthread_mutex_destroy(mutex)
                if (attrReady) pthread_mutexattr_destroy(attr)
                arena.clear()
                throw failure
            }
        }
    }
}
