package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShelfSorterTest {
    private fun item(
        id: Long,
        title: String,
        author: String? = null,
        importedAt: Long = 0,
        progressPage: Int? = null,
        progressAt: Long? = null,
    ) = ShelfComic(
        comic = Comic(
            id = id,
            title = title,
            author = author,
            format = ComicFormat.DIRECTORY,
            sourcePath = "/tmp/$id",
            coverKey = null,
            pageCount = 100,
            importedAt = importedAt,
            lastReadAt = progressAt,
        ),
        progress = progressPage?.let { ReadingProgress(bookId = id, pageIndex = it, updatedAt = progressAt ?: 0) },
    )

    private val items = listOf(
        item(id = 1, title = "beta", author = "Zeta", importedAt = 300, progressPage = 10, progressAt = 100),
        item(id = 2, title = "Alpha", author = null, importedAt = 100),
        item(id = 3, title = "Gamma", author = "alpha", importedAt = 200, progressPage = 5, progressAt = 500),
    )

    @Test
    fun `recent read puts read comics first by last read time`() {
        val sorted = ShelfSorter.sort(items, ShelfSort.RECENT_READ)

        assertEquals(listOf(3L, 1L, 2L), sorted.map { it.comic.id })
    }

    @Test
    fun `recent imported orders by import time descending`() {
        val sorted = ShelfSorter.sort(items, ShelfSort.RECENT_IMPORTED)

        assertEquals(listOf(1L, 3L, 2L), sorted.map { it.comic.id })
    }

    @Test
    fun `title sort is case insensitive`() {
        val sorted = ShelfSorter.sort(items, ShelfSort.TITLE)

        assertEquals(listOf("Alpha", "beta", "Gamma"), sorted.map { it.comic.title })
    }

    @Test
    fun `author sort keeps missing authors last`() {
        val sorted = ShelfSorter.sort(items, ShelfSort.AUTHOR)

        assertEquals(listOf(3L, 1L, 2L), sorted.map { it.comic.id })
    }

    @Test
    fun `recently read returns the newest progress`() {
        val recent = ShelfSorter.recentlyRead(items)

        assertEquals(3L, recent?.comic?.id)
    }

    @Test
    fun `recently read is null without any progress`() {
        val unread = listOf(item(id = 5, title = "unread"), item(id = 6, title = "unread2"))

        assertNull(ShelfSorter.recentlyRead(unread))
    }

    @Test
    fun `sorting does not mutate the input`() {
        val original = items.map { it.comic.id }

        ShelfSorter.sort(items, ShelfSort.TITLE)

        assertEquals(original, items.map { it.comic.id })
    }

    @Test
    fun `shelf comic exposes clamped page and percent`() {
        val started = items.first { it.comic.id == 1L }

        assertTrue(started.isStarted)
        assertEquals(10, started.currentPage)
        assertEquals(0.11f, started.percent, 0.0001f)
        assertEquals(100L, started.lastReadAt)

        val unread = items.first { it.comic.id == 2L }
        assertTrue(!unread.isStarted)
        assertEquals(0, unread.currentPage)
        assertEquals(0f, unread.percent)
    }

    @Test
    fun `search matches title or author ignoring case and trimming`() {
        assertEquals(listOf(2L, 3L), ShelfSorter.search(items, "alpha").map { it.comic.id })
        assertEquals(listOf(1L), ShelfSorter.search(items, "  ZETA ").map { it.comic.id })
        assertEquals(listOf(3L), ShelfSorter.search(items, "gamma").map { it.comic.id })
    }

    @Test
    fun `blank query returns the original list`() {
        assertEquals(items, ShelfSorter.search(items, ""))
        assertEquals(items, ShelfSorter.search(items, "   "))
    }

    @Test
    fun `search without matches returns empty`() {
        assertTrue(ShelfSorter.search(items, "不存在的关键字").isEmpty())
    }

    @Test
    fun `filter all keeps every item`() {
        assertEquals(items, ShelfSorter.filter(items, ShelfFilter.ALL))
    }

    @Test
    fun `filter local and online split by source`() {
        val online = item(id = 4, title = "online", importedAt = 400).let { base ->
            base.copy(
                comic = base.comic.copy(
                    format = ComicFormat.ONLINE,
                    sourceId = "src",
                    remoteUrl = "https://example.com/comic/4",
                ),
            )
        }
        val mixed = items + online

        assertEquals(listOf(1L, 2L, 3L), ShelfSorter.filter(mixed, ShelfFilter.LOCAL).map { it.comic.id })
        assertEquals(listOf(4L), ShelfSorter.filter(mixed, ShelfFilter.ONLINE).map { it.comic.id })
    }

    @Test
    fun `filter started and unread split by reading progress`() {
        assertEquals(listOf(1L, 3L), ShelfSorter.filter(items, ShelfFilter.STARTED).map { it.comic.id })
        assertEquals(listOf(2L), ShelfSorter.filter(items, ShelfFilter.UNREAD).map { it.comic.id })
    }
}
