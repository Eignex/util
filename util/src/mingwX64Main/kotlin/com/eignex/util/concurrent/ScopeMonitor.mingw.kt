@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@file:Suppress("MatchingDeclarationName", "Filename")

package com.eignex.util.concurrent

import kotlinx.cinterop.Arena
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.ptr
import platform.windows.AcquireSRWLockExclusive
import platform.windows.CONDITION_VARIABLE
import platform.windows.INFINITE
import platform.windows.InitializeConditionVariable
import platform.windows.InitializeSRWLock
import platform.windows.ReleaseSRWLockExclusive
import platform.windows.SRWLOCK
import platform.windows.SleepConditionVariableSRW
import platform.windows.WakeAllConditionVariable
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.createCleaner

internal actual class ScopeMonitor actual constructor() {
    private val arena = Arena()
    private val lock = arena.alloc<SRWLOCK>().also { InitializeSRWLock(it.ptr) }
    private val condition = arena.alloc<CONDITION_VARIABLE>().also { InitializeConditionVariable(it.ptr) }

    @Suppress("unused")
    private val cleaner = createCleaner(arena) { it.clear() }

    actual fun enter() = AcquireSRWLockExclusive(lock.ptr)

    actual fun exit() = ReleaseSRWLockExclusive(lock.ptr)

    actual fun await() {
        val ok = SleepConditionVariableSRW(condition.ptr, lock.ptr, INFINITE, 0u)
        check(ok != 0) { "SleepConditionVariableSRW failed" }
    }

    actual fun signalAll() = WakeAllConditionVariable(condition.ptr)
}
