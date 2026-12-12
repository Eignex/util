package com.eignex.util.io

import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BinaryFilesTest {
    @Test
    fun `compressed binary input preserves nontext bytes`() {
        val path = Files.createTempFile("util-bytes-", ".gz")
        val bytes = byteArrayOf(0, -1, 10, -128, 42)
        try {
            GZIPOutputStream(Files.newOutputStream(path)).use { it.write(bytes) }

            val actual = openBinaryFile(path.toString()).use { source ->
                generateSequence(source::next).flatMap { it.asSequence() }.toList().toByteArray()
            }

            assertContentEquals(bytes, actual)
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun `closing a binary source stops future reads`() {
        val path = Files.createTempFile("util-bytes-", ".bin")
        try {
            Files.write(path, ByteArray(131_072))
            val source = openBinaryFile(path.toString())

            source.use { assertNotNull(it.next()) }

            assertNull(source.next())
        } finally {
            Files.deleteIfExists(path)
        }
    }
}
