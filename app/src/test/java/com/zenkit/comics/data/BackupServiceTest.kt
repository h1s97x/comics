package com.zenkit.comics.data

import com.zenkit.comics.domain.AppSettings
import com.zenkit.comics.domain.BackupBookmark
import com.zenkit.comics.domain.BackupCodec
import com.zenkit.comics.domain.BackupComic
import com.zenkit.comics.domain.BackupDecodeResult
import com.zenkit.comics.domain.BackupProgress
import com.zenkit.comics.domain.BackupSettings
import com.zenkit.comics.domain.BackupSnapshot
import com.zenkit.comics.domain.BackupSource
import com.zenkit.comics.domain.Bookmark
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ComicFormat
import com.zenkit.comics.domain.PageRotation
import com.zenkit.comics.domain.ReaderBackground
import com.zenkit.comics.domain.ReaderSettings
import com.zenkit.comics.domain.ReadingDirection
import com.zenkit.comics.domain.ReadingMode
import com.zenkit.comics.domain.ReadingProgress
import com.zenkit.comics.domain.ShelfComic
import com.zenkit.comics.domain.ShelfSort
import com.zenkit.comics.domain.ThemeMode
import com.zenkit.comics.domain.source.SourceRule
import com.zenkit.comics.domain.source.SourceSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupServiceTest {
    private class FakeComicRepository : ComicRepository {
        val comics = mutableListOf<Comic>()
        val progress = mutableMapOf<Long, ReadingProgress>()
        val bookmarks = mutableListOf<Bookmark>()
        private var nextId = 1L
        private var nextBookmarkId = 1L

        override fun observeShelf(): Flow<List<ShelfComic>> = flowOf(comics.map { ShelfComic(it, progress[it.id]) })

        override fun observeBookmarks(bookId: Long): Flow<List<Bookmark>> =
            flowOf(bookmarks.filter { it.bookId == bookId })

        override suspend fun getComic(bookId: Long): Comic? = comics.firstOrNull { it.id == bookId }

        override suspend fun getAllComics(): List<Comic> = comics.sortedBy { it.id }

        override suspend fun getAllProgress(): List<ReadingProgress> = progress.values.toList()

        override suspend fun getAllBookmarks(): List<Bookmark> = bookmarks.toList()

        override suspend fun findOnlineComic(sourceId: String, remoteUrl: String): Comic? =
            comics.firstOrNull { it.isOnline && it.sourceId == sourceId && it.remoteUrl == remoteUrl }

        override suspend fun getProgress(bookId: Long): ReadingProgress? = progress[bookId]

        override suspend fun insertComic(comic: Comic): Long {
            val id = nextId++
            comics.add(comic.copy(id = id))
            return id
        }

        override suspend fun updatePageCount(bookId: Long, pageCount: Int) {
            val index = comics.indexOfFirst { it.id == bookId }
            if (index >= 0) comics[index] = comics[index].copy(pageCount = pageCount)
        }

        override suspend fun saveProgress(
            bookId: Long,
            pageIndex: Int,
            now: Long,
            chapterUrl: String?,
            chapterTitle: String?,
        ) {
            progress[bookId] = ReadingProgress(
                bookId = bookId,
                pageIndex = pageIndex,
                updatedAt = now,
                chapterUrl = chapterUrl,
                chapterTitle = chapterTitle,
            )
            val index = comics.indexOfFirst { it.id == bookId }
            if (index >= 0) comics[index] = comics[index].copy(lastReadAt = now)
        }

        override suspend fun addBookmark(bookId: Long, pageIndex: Int, now: Long): Bookmark {
            val bookmark = Bookmark(id = nextBookmarkId++, bookId = bookId, pageIndex = pageIndex, createdAt = now)
            bookmarks.add(bookmark)
            return bookmark
        }

        override suspend fun deleteBookmark(bookmarkId: Long) {
            bookmarks.removeAll { it.id == bookmarkId }
        }

        override suspend fun deleteComic(bookId: Long) {
            comics.removeAll { it.id == bookId }
            progress.remove(bookId)
            bookmarks.removeAll { it.bookId == bookId }
        }
    }

    private class FakeSettingsGateway(var settings: AppSettings = AppSettings()) : BackupSettingsGateway {
        override suspend fun current(): AppSettings = settings

        override suspend fun replace(settings: AppSettings) {
            this.settings = settings
        }
    }

    private class FakeSourceRepository : SourceRepository {
        val stored = linkedMapOf<String, StoredSource>()

        override fun observeSources(): Flow<List<SourceSummary>> = flowOf(stored.values.map { it.summary })

        override suspend fun getSource(id: String): SourceRule? = null

        override suspend fun getStoredSource(id: String): StoredSource? = stored[id]

        override suspend fun getAllStoredSources(): List<StoredSource> = stored.values.toList()

        override suspend fun restoreSource(stored: StoredSource) {
            this.stored[stored.summary.id] = stored
        }

        override suspend fun saveSource(rule: SourceRule, rawJson: String, now: Long, enabled: Boolean) = Unit

        override suspend fun setEnabled(id: String, enabled: Boolean, now: Long) = Unit

        override suspend fun deleteSource(id: String) = Unit
    }

    private fun localComic(title: String, pageCount: Int = 10, format: ComicFormat = ComicFormat.CBZ): Comic = Comic(
        id = 0L,
        title = title,
        author = "作者",
        format = format,
        sourcePath = "/data/$title",
        coverKey = "001.jpg",
        pageCount = pageCount,
        importedAt = 100L,
        lastReadAt = null,
    )

    private fun onlineComic(title: String, sourceId: String = "s1", url: String = "https://example.com/c/1"): Comic = Comic(
        id = 0L,
        title = title,
        author = null,
        format = ComicFormat.ONLINE,
        sourcePath = "",
        coverKey = null,
        pageCount = 0,
        importedAt = 200L,
        lastReadAt = null,
        sourceId = sourceId,
        remoteUrl = url,
        coverUrl = "https://example.com/cover.jpg",
    )

    @Test
    fun `exportBackup writes settings sources shelf progress and bookmarks into verifiable json`() = runBlocking<Unit> {
        val repo = FakeComicRepository()
        val localId = repo.insertComic(localComic("本地书"))
        val onlineId = repo.insertComic(onlineComic("在线书"))
        repo.saveProgress(localId, pageIndex = 4, now = 1500L)
        repo.saveProgress(onlineId, pageIndex = 2, now = 1600L, chapterUrl = "https://example.com/c/1/ch2", chapterTitle = "第 2 话")
        repo.addBookmark(localId, pageIndex = 3, now = 1700L)
        repo.addBookmark(onlineId, pageIndex = 1, now = 1800L)
        // 孤立进度（指向不存在的书）不应出现在备份中
        repo.progress[999L] = ReadingProgress(bookId = 999L, pageIndex = 0, updatedAt = 1L)

        val gateway = FakeSettingsGateway(
            AppSettings(
                themeMode = ThemeMode.DARK,
                shelfSort = ShelfSort.AUTHOR,
                reader = ReaderSettings(
                    readingMode = ReadingMode.SCROLL,
                    direction = ReadingDirection.RTL,
                    cropMargins = true,
                    pageRotation = PageRotation.ROTATE_180,
                    landscapeDoublePage = false,
                ),
            ),
        )
        val sources = FakeSourceRepository()
        sources.restoreSource(
            StoredSource(
                summary = SourceSummary(
                    id = "s1",
                    name = "图源一",
                    version = "1.0",
                    description = "说明",
                    enabled = false,
                    importedAt = 10L,
                    updatedAt = 20L,
                ),
                ruleJson = """{"id":"s1"}""",
            ),
        )
        val service = BackupService(repo, gateway, sources, now = { 9_999L })

        val text = service.exportBackup()
        assertTrue(text.contains("\"format\":\"${BackupCodec.FORMAT}\""))
        assertTrue(text.contains("\"version\":${BackupCodec.VERSION}"))

        val decoded = BackupCodec.decode(text)
        assertTrue(decoded is BackupDecodeResult.Valid)
        val snapshot = decoded.snapshot
        assertEquals(BackupSettings(ThemeMode.DARK, ShelfSort.AUTHOR, gateway.settings.reader), snapshot.settings)
        assertEquals(1, snapshot.sources.size)
        assertEquals("s1", snapshot.sources.single().id)
        assertEquals("""{"id":"s1"}""", snapshot.sources.single().ruleJson)
        assertEquals(false, snapshot.sources.single().enabled)
        assertEquals(listOf("本地书", "在线书"), snapshot.comics.map { it.title })
        assertEquals(listOf(ComicFormat.CBZ, ComicFormat.ONLINE), snapshot.comics.map { it.format })
        assertEquals("s1", snapshot.comics[1].sourceId)
        assertEquals("https://example.com/c/1", snapshot.comics[1].remoteUrl)
        assertEquals(listOf(0, 1), snapshot.progress.map { it.comicIndex })
        assertEquals(listOf(4, 2), snapshot.progress.map { it.pageIndex })
        assertEquals("第 2 话", snapshot.progress[1].chapterTitle)
        assertEquals("https://example.com/c/1/ch2", snapshot.progress[1].chapterUrl)
        assertEquals(listOf(0, 1), snapshot.bookmarks.map { it.comicIndex })
        assertEquals(listOf(3, 1), snapshot.bookmarks.map { it.pageIndex })
    }

    @Test
    fun `importBackup restores settings sources and merges shelf progress and bookmarks`() = runBlocking<Unit> {
        val repo = FakeComicRepository()
        val existingOnlineId = repo.insertComic(onlineComic("已有的在线书"))
        val existingLocalId = repo.insertComic(localComic("已存在的本地书", pageCount = 12))
        // 已存在的在线书进度比备份更新，不应被覆盖
        repo.saveProgress(existingOnlineId, pageIndex = 9, now = 500L)
        repo.addBookmark(existingOnlineId, pageIndex = 3, now = 500L)

        val backup = BackupSnapshot(
            settings = BackupSettings(
                themeMode = ThemeMode.LIGHT,
                shelfSort = ShelfSort.TITLE,
                reader = ReaderSettings(readingMode = ReadingMode.DOUBLE, background = ReaderBackground.WHITE),
            ),
            sources = listOf(
                BackupSource(
                    id = "s1",
                    name = "恢复图源",
                    version = "2.0",
                    description = "来自备份",
                    enabled = true,
                    ruleJson = """{"id":"s1","name":"恢复图源"}""",
                    importedAt = 1000L,
                    updatedAt = 2000L,
                ),
            ),
            comics = listOf(
                BackupComic(
                    title = "已有的在线书",
                    author = null,
                    format = ComicFormat.ONLINE,
                    coverKey = null,
                    pageCount = 0,
                    importedAt = 1L,
                    lastReadAt = null,
                    sourceId = "s1",
                    remoteUrl = "https://example.com/c/1",
                    coverUrl = null,
                ),
                BackupComic(
                    title = "已存在的本地书",
                    author = "作者",
                    format = ComicFormat.CBZ,
                    coverKey = "001.jpg",
                    pageCount = 12,
                    importedAt = 1L,
                    lastReadAt = null,
                    sourceId = null,
                    remoteUrl = null,
                    coverUrl = null,
                ),
                BackupComic(
                    title = "新的在线书",
                    author = "新作者",
                    format = ComicFormat.ONLINE,
                    coverKey = null,
                    pageCount = 5,
                    importedAt = 300L,
                    lastReadAt = 350L,
                    sourceId = "s1",
                    remoteUrl = "https://example.com/c/2",
                    coverUrl = "https://example.com/c2.jpg",
                ),
                BackupComic(
                    title = "本机没有的本地书",
                    author = null,
                    format = ComicFormat.ZIP,
                    coverKey = null,
                    pageCount = 3,
                    importedAt = 50L,
                    lastReadAt = null,
                    sourceId = null,
                    remoteUrl = null,
                    coverUrl = null,
                ),
            ),
            progress = listOf(
                BackupProgress(comicIndex = 0, pageIndex = 1, updatedAt = 300L, chapterUrl = null, chapterTitle = null),
                BackupProgress(comicIndex = 1, pageIndex = 6, updatedAt = 800L, chapterUrl = null, chapterTitle = null),
                BackupProgress(
                    comicIndex = 2,
                    pageIndex = 2,
                    updatedAt = 900L,
                    chapterUrl = "https://example.com/c/2/ch1",
                    chapterTitle = "第 1 话",
                ),
                BackupProgress(comicIndex = 3, pageIndex = 1, updatedAt = 100L, chapterUrl = null, chapterTitle = null),
            ),
            bookmarks = listOf(
                BackupBookmark(comicIndex = 0, pageIndex = 3, createdAt = 10L),
                BackupBookmark(comicIndex = 0, pageIndex = 4, createdAt = 20L),
                BackupBookmark(comicIndex = 0, pageIndex = 4, createdAt = 21L),
                BackupBookmark(comicIndex = 1, pageIndex = 0, createdAt = 30L),
                BackupBookmark(comicIndex = 2, pageIndex = 0, createdAt = 40L),
                BackupBookmark(comicIndex = 3, pageIndex = 2, createdAt = 50L),
            ),
        )
        val text = BackupCodec.encode(backup, createdAt = 123L)

        val gateway = FakeSettingsGateway()
        val sources = FakeSourceRepository()
        val service = BackupService(repo, gateway, sources)

        val result = service.importBackup(text)
        assertTrue(result is BackupImportResult.Success)
        assertEquals(
            BackupReport(
                sourcesRestored = 1,
                comicsAdded = 1,
                comicsMatched = 2,
                comicsSkipped = 1,
                progressRestored = 2,
                bookmarksRestored = 3,
            ),
            result.report,
        )

        // 设置被整组恢复
        assertEquals(ThemeMode.LIGHT, gateway.settings.themeMode)
        assertEquals(ShelfSort.TITLE, gateway.settings.shelfSort)
        assertEquals(ReadingMode.DOUBLE, gateway.settings.reader.readingMode)
        assertEquals(ReaderBackground.WHITE, gateway.settings.reader.background)

        // 图源按原样恢复
        val storedSource = sources.stored["s1"]
        assertNotNull(storedSource)
        assertEquals("恢复图源", storedSource.summary.name)
        assertEquals(1000L, storedSource.summary.importedAt)
        assertEquals(2000L, storedSource.summary.updatedAt)
        assertEquals(true, storedSource.summary.enabled)

        // 书架：新增 1 本在线书，本地缺失的跳过
        assertEquals(3, repo.comics.size)
        val added = repo.comics.first { it.title == "新的在线书" }
        assertEquals(ComicFormat.ONLINE, added.format)
        assertEquals("s1", added.sourceId)
        assertEquals("https://example.com/c/2", added.remoteUrl)
        assertEquals("https://example.com/c2.jpg", added.coverUrl)
        assertEquals(5, added.pageCount)
        assertEquals(300L, added.importedAt)
        // 备份里的进度（updatedAt = 900）比条目自身的 lastReadAt（350）更新，恢复进度后 lastReadAt 随进度更新
        assertEquals(900L, added.lastReadAt)
        assertEquals("新作者", added.author)
        assertTrue(repo.comics.none { it.title == "本机没有的本地书" })

        // 进度：已有更新进度的在线书不被旧备份覆盖；匹配的本地书与新在线书恢复
        assertEquals(9, repo.progress.getValue(existingOnlineId).pageIndex)
        assertEquals(500L, repo.progress.getValue(existingOnlineId).updatedAt)
        assertEquals(6, repo.progress.getValue(existingLocalId).pageIndex)
        assertEquals(800L, repo.progress.getValue(existingLocalId).updatedAt)
        assertEquals(2, repo.progress.getValue(added.id).pageIndex)
        assertEquals("第 1 话", repo.progress.getValue(added.id).chapterTitle)
        assertEquals("https://example.com/c/2/ch1", repo.progress.getValue(added.id).chapterUrl)
        assertEquals(3, repo.progress.size)

        // 书签：已有页 3 不重复，备份内重复页 4 只加一次，未匹配本地书的书签跳过
        assertEquals(listOf(3, 4), repo.bookmarks.filter { it.bookId == existingOnlineId }.map { it.pageIndex })
        assertEquals(listOf(0), repo.bookmarks.filter { it.bookId == existingLocalId }.map { it.pageIndex })
        assertEquals(listOf(0), repo.bookmarks.filter { it.bookId == added.id }.map { it.pageIndex })
        assertEquals(4, repo.bookmarks.size)
    }

    @Test
    fun `importBackup replaces older progress and skips non newer one`() = runBlocking<Unit> {
        val repo = FakeComicRepository()
        val bookId = repo.insertComic(localComic("旧进度书", pageCount = 8))
        repo.saveProgress(bookId, pageIndex = 1, now = 100L)
        val snapshot = BackupSnapshot(
            comics = listOf(
                BackupComic(
                    title = "旧进度书",
                    author = "作者",
                    format = ComicFormat.CBZ,
                    coverKey = "001.jpg",
                    pageCount = 8,
                    importedAt = 100L,
                    lastReadAt = null,
                    sourceId = null,
                    remoteUrl = null,
                    coverUrl = null,
                ),
            ),
            progress = listOf(
                BackupProgress(comicIndex = 0, pageIndex = 5, updatedAt = 200L, chapterUrl = null, chapterTitle = null),
            ),
        )
        val service = BackupService(repo, FakeSettingsGateway(), FakeSourceRepository())

        val result = service.importBackup(BackupCodec.encode(snapshot, createdAt = 1L))
        assertTrue(result is BackupImportResult.Success)
        assertEquals(1, result.report.progressRestored)
        assertEquals(5, repo.progress.getValue(bookId).pageIndex)

        // 再次导入同一份（时间戳相同不算更新）不应重复恢复
        val again = service.importBackup(BackupCodec.encode(snapshot, createdAt = 2L))
        assertTrue(again is BackupImportResult.Success)
        assertEquals(0, again.report.progressRestored)
        assertEquals(1, again.report.comicsMatched)
        assertEquals(0, again.report.comicsAdded)
    }

    @Test
    fun `importBackup returns failure for invalid or tampered text without touching data`() = runBlocking<Unit> {
        val repo = FakeComicRepository()
        val gateway = FakeSettingsGateway(AppSettings(themeMode = ThemeMode.SYSTEM))
        val service = BackupService(repo, gateway, FakeSourceRepository())

        val garbage = service.importBackup("not a backup")
        assertTrue(garbage is BackupImportResult.Failure)
        assertTrue(garbage.message.contains("不是有效的 JSON 对象"))

        val valid = BackupCodec.encode(
            BackupSnapshot(
                settings = BackupSettings(themeMode = ThemeMode.DARK),
                comics = listOf(
                    BackupComic(
                        title = "会被篡改的书",
                        author = null,
                        format = ComicFormat.ZIP,
                        coverKey = null,
                        pageCount = 1,
                        importedAt = 1L,
                        lastReadAt = null,
                        sourceId = null,
                        remoteUrl = null,
                        coverUrl = null,
                    ),
                ),
            ),
            createdAt = 1L,
        )
        val tampered = service.importBackup(valid.replace("会被篡改的书", "被篡改的书"))
        assertTrue(tampered is BackupImportResult.Failure)
        assertTrue(tampered.message.contains("校验失败"))

        assertTrue(repo.comics.isEmpty())
        assertEquals(ThemeMode.SYSTEM, gateway.settings.themeMode)
        assertNull(repo.progress[1L])
    }
}
