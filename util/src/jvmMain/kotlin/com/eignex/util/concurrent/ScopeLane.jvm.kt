package com.eignex.util.concurrent

import java.util.concurrent.locks.LockSupport

internal actual class ScopeLane actual constructor(action: () -> Unit) {
    private val thread = Thread(action).apply {
        isDaemon = true
        start()
    }

    actual fun join() {
        var interrupted = false
        while (thread.isAlive) {
            try {
                thread.join()
            } catch (_: InterruptedException) {
                interrupted = true
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt()
            throw InterruptedException("Interrupted while joining execution scope")
        }
    }
}

internal actual fun currentLane(): Any = Thread.currentThread()

internal actual fun idleLane() = LockSupport.parkNanos(100_000L)
