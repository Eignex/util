@file:OptIn(kotlin.native.concurrent.ObsoleteWorkersApi::class)

package com.eignex.util.concurrent

import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker

internal actual class ScopeLane actual constructor(action: () -> Unit) {
    private val worker = Worker.start()
    private val future = runCatching {
        worker.execute(TransferMode.SAFE, { action }, ::runLane)
    }.onFailure { failure ->
        runCatching { worker.requestTermination().result }.onFailure(failure::addSuppressed)
    }.getOrThrow()

    actual fun join() {
        try {
            future.result.getOrThrow()
        } finally {
            worker.requestTermination().result
        }
    }
}

internal actual fun currentLane(): Any = Worker.current.id

internal actual fun idleLane() {
    Worker.current.park(100L, process = false)
}

private fun runLane(action: () -> Unit): Result<Unit> = runCatching(action)
