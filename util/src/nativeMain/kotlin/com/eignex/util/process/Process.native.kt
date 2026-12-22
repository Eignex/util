@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.eignex.util.process

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.ferror
import platform.posix.fflush
import platform.posix.fwrite
import platform.posix.getenv
import platform.posix.stderr
import platform.posix.stdout

/** Read the environment name derived from [name]. */
actual fun processProperty(name: String): String? {
    // getenv takes a C string and would otherwise look up just the prefix.
    if ('\u0000' in name) return null
    return getenv(name.uppercase().replace('.', '_'))?.toKString()
}

/** Write a line to standard error. */
actual fun printErrorLine(message: String) {
    val line = (message + '\n').encodeToByteArray()
    line.usePinned { fwrite(it.addressOf(0), 1u, line.size.toULong(), stderr) }
}

/** Flush standard output and report stream errors. */
actual fun flushStandardOutput() {
    check(fflush(stdout) == 0 && ferror(stdout) == 0) { "Standard output failed" }
}

/** Terminate the Native process. */
actual fun exitProcess(status: Int): Nothing = kotlin.system.exitProcess(status)
