package com.zenkit.comics.data

import com.zenkit.comics.domain.PageSize
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComicIndexStoreTest {
    private fun staging(): File = Files.createTempDirectory("comics-index-test").toFile()

    private fun sourceDir(staging: File): File = File(staging, "source").apply { mkdirs() }

    @Test
    fun `staging dir is derived from both source layouts`() {
        val staging = staging()
        val source = sourceDir(staging)

        assertEquals(staging.absolutePath, stagingDirOf(source.absolutePath)?.absolutePath)
        assertEquals(
            staging.absolutePath,
            stagingDirOf(File(source, "vol1.cbz").absolutePath)?.absolutePath,
        )
    }

    @Test
    fun `loose paths have no staging dir`() {
        val loose = staging().resolve("vol1.cbz")

        assertNull(stagingDirOf(loose.absolutePath))
        assertNull(stagingDirOf("source"))
    }

    @Test
    fun `index round trips through the staging directory`() {
        val source = sourceDir(staging())

        ComicIndexStore.save(source.absolutePath, listOf("a.jpg", "sub/b.png"))

        assertEquals(listOf("a.jpg", "sub/b.png"), ComicIndexStore.load(source.absolutePath))
    }

    @Test
    fun `missing index returns null`() {
        val source = sourceDir(staging())

        assertNull(ComicIndexStore.load(source.absolutePath))
    }

    @Test
    fun `save ignores empty and malformed page lists`() {
        val staging = staging()
        val source = sourceDir(staging)

        ComicIndexStore.save(source.absolutePath, emptyList())
        ComicIndexStore.save(source.absolutePath, listOf("a.jpg", "bad\tname.jpg"))
        ComicIndexStore.save(source.absolutePath, listOf(""))

        assertNull(ComicIndexStore.load(source.absolutePath))
        assertTrue(!File(staging, "index.v1").exists())
    }

    @Test
    fun `load skips malformed lines`() {
        val staging = staging()
        val source = sourceDir(staging)
        File(staging, "index.v1").writeText("a.jpg\n\nb\tc.jpg\nb.png")

        assertEquals(listOf("a.jpg", "b.png"), ComicIndexStore.load(source.absolutePath))
    }

    @Test
    fun `page sizes append and load with invalid lines ignored`() {
        val staging = staging()
        val source = sourceDir(staging)

        PageSizeStore.append(source.absolutePath, 0, PageSize(800, 1200))
        PageSizeStore.append(source.absolutePath, 1, PageSize(1600, 800))
        PageSizeStore.append(source.absolutePath, -1, PageSize(10, 10))
        PageSizeStore.append(source.absolutePath, 2, PageSize(0, 100))
        File(staging, "sizes.v1").appendText("oops\n3\tx\t100\n")

        val sizes = PageSizeStore.load(source.absolutePath)

        assertEquals(2, sizes.size)
        assertEquals(PageSize(800, 1200), sizes[0])
        assertEquals(PageSize(1600, 800), sizes[1])
    }

    @Test
    fun `caching is skipped outside the staging layout`() {
        val loose = staging().resolve("vol1.cbz")

        ComicIndexStore.save(loose.absolutePath, listOf("a.jpg"))
        PageSizeStore.append(loose.absolutePath, 0, PageSize(100, 200))

        assertNull(ComicIndexStore.load(loose.absolutePath))
        assertTrue(PageSizeStore.load(loose.absolutePath).isEmpty())
    }
}
