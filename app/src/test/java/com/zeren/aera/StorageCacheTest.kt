package com.zeren.aera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class StorageCacheTest {
    @Test
    fun directoryBytesCountsNestedFilesAndHandlesMissingRoot() {
        val root = Files.createTempDirectory("dsh-storage-test").toFile()
        try {
            File(root, "one.bin").writeBytes(ByteArray(4))
            val sub = File(root, "nested").apply { mkdirs() }
            File(sub, "two.bin").writeBytes(ByteArray(7))
            assertEquals(11L, directoryBytes(root))
            assertEquals(0L, directoryBytes(File(root, "missing")))
            assertEquals(0L, directoryBytes(null))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun clearDirectoryContentsRemovesChildrenAndHandlesMissingRoot() {
        val root = Files.createTempDirectory("dsh-storage-clear-test").toFile()
        try {
            File(root, "top.bin").writeBytes(ByteArray(5))
            val sub = File(root, "nested").apply { mkdirs() }
            File(sub, "inner.bin").writeBytes(ByteArray(8))

            assertTrue(clearDirectoryContents(root))
            assertTrue(root.exists())
            assertEquals(0L, directoryBytes(root))
            assertTrue(clearDirectoryContents(File(root, "missing")))
            assertTrue(clearDirectoryContents(null))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun clearDirectoryContentsReportsPartialFailureWithoutSkippingOtherFiles() {
        val root = Files.createTempDirectory("dsh-storage-partial-test").toFile()
        try {
            val removable = File(root, "removable.bin").apply { writeBytes(ByteArray(6)) }
            val locked = object : File(root, "locked.bin") {
                override fun isDirectory(): Boolean = false
                override fun isFile(): Boolean = true
                override fun exists(): Boolean = true
                override fun delete(): Boolean = false
            }
            val fakeRoot = object : File(root.path) {
                override fun exists(): Boolean = true
                override fun listFiles(): Array<File> = arrayOf(locked, removable)
            }

            assertFalse(clearDirectoryContents(fakeRoot))
            assertFalse(removable.exists())

            val unreadableRoot = object : File(root.path) {
                override fun exists(): Boolean = true
                override fun listFiles(): Array<File>? = null
            }
            assertFalse(clearDirectoryContents(unreadableRoot))
        } finally {
            root.deleteRecursively()
        }
    }
}
