package com.zenkit.comics.data

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoverThumbStoreTest {
    private fun tempDir(name: String): File = Files.createTempDirectory(name).toFile()

    @Test
    fun `local thumbnails live inside the staging directory`() {
        val staging = tempDir("cover-thumb-local")
        val source = File(staging, "source").apply { mkdirs() }
        val store = CoverThumbStore(File(staging, "online"))

        val file = store.localFile(source.absolutePath)

        assertNotNull(file)
        assertEquals(File(staging, CoverThumbStore.LOCAL_NAME).absolutePath, file.absolutePath)
        assertNull(store.localFile(File(staging, "loose.cbz").absolutePath))
    }

    @Test
    fun `write and read round trip creates parent directories`() {
        val dir = tempDir("cover-thumb-roundtrip")
        val store = CoverThumbStore(File(dir, "nested/online"))
        val file = store.onlineFile(bookId = 7L, reqW = 320, reqH = 480)
        val bytes = byteArrayOf(1, 2, 3, 4)

        assertTrue(store.write(file, bytes))

        assertTrue(file.isFile)
        assertEquals("7_320x480.v1.jpg", file.name)
        assertContentEquals(bytes, store.read(file))
        assertFalse(File(file.parentFile, file.name + ".tmp").exists())
    }

    @Test
    fun `write replaces existing content and rejects empty input`() {
        val dir = tempDir("cover-thumb-replace")
        val store = CoverThumbStore(dir)
        val file = store.onlineFile(1L, 100, 100)

        assertTrue(store.write(file, byteArrayOf(1, 2)))
        assertTrue(store.write(file, byteArrayOf(9)))
        assertContentEquals(byteArrayOf(9), store.read(file))

        assertFalse(store.write(file, ByteArray(0)))
        assertFalse(store.write(null, byteArrayOf(1)))
        assertContentEquals(byteArrayOf(9), store.read(file))
    }

    @Test
    fun `read returns null for missing or empty files`() {
        val dir = tempDir("cover-thumb-missing")
        val store = CoverThumbStore(dir)

        assertNull(store.read(null))
        assertNull(store.read(File(dir, "absent.jpg")))
        val empty = File(dir, "empty.jpg").apply { writeBytes(ByteArray(0)) }
        assertNull(store.read(empty))
    }

    @Test
    fun `clearOnline removes only matching book thumbnails`() {
        val dir = tempDir("cover-thumb-clear-online")
        val store = CoverThumbStore(dir)
        val target1 = store.onlineFile(12L, 100, 100)
        val target2 = store.onlineFile(12L, 200, 200)
        val other = store.onlineFile(120L, 100, 100)
        val unrelated = File(dir, "12_notes.txt")
        listOf(target1, target2, other, unrelated).forEach { it.writeBytes(byteArrayOf(1)) }

        store.clearOnline(12L)

        assertFalse(target1.exists())
        assertFalse(target2.exists())
        assertTrue(other.exists())
        assertTrue(unrelated.exists())
    }

    @Test
    fun `clearLocal deletes the staging thumbnail only`() {
        val staging = tempDir("cover-thumb-clear-local")
        val source = File(staging, "source").apply { mkdirs() }
        val store = CoverThumbStore(File(staging, "online"))
        val thumb = store.localFile(source.absolutePath)!!
        thumb.writeBytes(byteArrayOf(5))
        val keeper = File(staging, "index.v1").apply { writeText("a.jpg") }

        store.clearLocal(source.absolutePath)

        assertFalse(thumb.exists())
        assertTrue(keeper.exists())
        store.clearLocal(File(staging, "loose.cbz").absolutePath)
    }
}
