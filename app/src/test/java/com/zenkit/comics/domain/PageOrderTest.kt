package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageOrderTest {
    @Test
    fun `image extensions are recognised case insensitively`() {
        listOf("a.jpg", "a.JPEG", "b.png", "c.webp", "d.gif", "e.bmp").forEach { name ->
            assertTrue(ImageFiles.isImage(name), name)
        }
        listOf("a.txt", "a.zip", "jpg", ".jpg", "a.", "a.jpg.txt").forEach { name ->
            assertFalse(ImageFiles.isImage(name), name)
        }
    }

    @Test
    fun `comic info file is recognised case insensitively`() {
        assertTrue(ImageFiles.isComicInfo("ComicInfo.xml"))
        assertTrue(ImageFiles.isComicInfo("comicinfo.XML"))
        assertFalse(ImageFiles.isComicInfo("comicinfo.txt"))
    }

    @Test
    fun `hidden and macos segments are ignored`() {
        assertTrue(ImageFiles.isIgnoredSegment(""))
        assertTrue(ImageFiles.isIgnoredSegment(".git"))
        assertTrue(ImageFiles.isIgnoredSegment("__MACOSX"))
        assertTrue(ImageFiles.isIgnoredSegment("__macosx"))
        assertFalse(ImageFiles.isIgnoredSegment("pages"))
    }

    @Test
    fun `entry paths are normalised`() {
        assertEquals("a/b.jpg", ImageFiles.normalizeEntryPath("./a/b.jpg"))
        assertEquals("a/b.jpg", ImageFiles.normalizeEntryPath("/a/b.jpg"))
        assertEquals("a/b.jpg", ImageFiles.normalizeEntryPath("a\\b.jpg"))
        assertEquals("a/b.jpg", ImageFiles.normalizeEntryPath("././a/b.jpg"))
        assertEquals("", ImageFiles.normalizeEntryPath("./"))
    }

    @Test
    fun `paths with hidden segments are ignored`() {
        assertTrue(ImageFiles.isIgnoredPath("a/.hidden/b.jpg"))
        assertTrue(ImageFiles.isIgnoredPath("__MACOSX/._b.jpg"))
        assertFalse(ImageFiles.isIgnoredPath("a/b.jpg"))
    }

    @Test
    fun `sortPages filters non images and sorts naturally`() {
        val pages = PageOrder.sortPages(
            listOf(
                "page10.jpg",
                "page2.jpg",
                "page1.jpg",
                "notes.txt",
                "__MACOSX/._page1.jpg",
                ".hidden/page9.jpg",
                "extra/page3.png",
                "",
            ),
        )

        assertEquals(
            listOf("extra/page3.png", "page1.jpg", "page2.jpg", "page10.jpg"),
            pages,
        )
    }

    @Test
    fun `sortPages normalises entry paths`() {
        val pages = PageOrder.sortPages(listOf("./page2.jpg", "/page1.jpg"))

        assertEquals(listOf("page1.jpg", "page2.jpg"), pages)
    }

    @Test
    fun `sortPages keeps nested chapters in natural order`() {
        val pages = PageOrder.sortPages(
            listOf("ch10/002.jpg", "ch2/010.jpg", "ch2/002.jpg", "ch10/001.jpg"),
        )

        assertEquals(
            listOf("ch2/002.jpg", "ch2/010.jpg", "ch10/001.jpg", "ch10/002.jpg"),
            pages,
        )
    }
}
