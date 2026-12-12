@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.eignex.util.io

import kotlinx.cinterop.convert
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import platform.posix.mkdir
import platform.posix.mkdtemp
import platform.posix.rmdir
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BinaryFilesTest {
    @Test
    fun `compressed binary input rejects a directory before starting a decompressor`() = memScoped {
        val temporary = requireNotNull(mkdtemp("/tmp/util-binary-XXXXXX".cstr.getPointer(this))).toKString()
        val path = "$temporary/input.gz"
        try {
            assertEquals(0, mkdir(path, 0x1c0.convert()))

            val error = assertFailsWith<IllegalArgumentException> { openBinaryFile(path).use { it.next() } }

            assertContains(error.message.orEmpty(), "must be a regular file")
        } finally {
            rmdir(path)
            rmdir(temporary)
        }
    }
}
