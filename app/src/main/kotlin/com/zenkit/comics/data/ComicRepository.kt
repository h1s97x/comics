package com.zenkit.comics.data

import android.content.Context
import com.zenkit.comics.domain.Bookmark
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ReadingProgress
import com.zenkit.comics.domain.ShelfComic
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID

/** 应用私有目录中保存导入后的漫画文件。 */
class ComicFileStore(context: Context) {
    private val root = File(context.filesDir, "comics")

    /** 为一次导入创建独立暂存目录（<root>/<uuid>），失败或删除时整目录清理。 */
    fun newStagingDir(): File = File(root, UUID.randomUUID().toString()).also { it.mkdirs() }

    fun sourceDir(staging: File): File = File(staging, "source").also { it.mkdirs() }

    /** 删除导入源，仅清理漫画私有目录内的 <staging>/source 目录。 */
    fun deleteSource(sourcePath: String) {
        val source = File(sourcePath)
        val staging = if (source.parentFile?.name == "source") source.parentFile?.parentFile else source.parentFile
        if (staging == null || !isInsideRoot(staging)) return
        staging.deleteRecursively()
    }

    private fun isInsideRoot(dir: File): Boolean = runCatching {
        val rootPath = root.canonicalPath + File.separator
        dir.canonicalPath.startsWith(rootPath)
    }.getOrDefault(false)
}

/** 书架、阅读进度与书签的统一数据入口（实现可有 Room / 内存两种）。 */
interface ComicRepository {
    fun observeShelf(): Flow<List<ShelfComic>>

    fun observeBookmarks(bookId: Long): Flow<List<Bookmark>>

    suspend fun getComic(bookId: Long): Comic?

    /** 全部书架条目（按 id 升序），用于导出备份。 */
    suspend fun getAllComics(): List<Comic>

    /** 全部阅读进度，用于导出备份。 */
    suspend fun getAllProgress(): List<ReadingProgress>

    /** 全部书签，用于导出备份与导入时去重。 */
    suspend fun getAllBookmarks(): List<Bookmark>

    suspend fun findOnlineComic(sourceId: String, remoteUrl: String): Comic?

    suspend fun getProgress(bookId: Long): ReadingProgress?

    suspend fun insertComic(comic: Comic): Long

    suspend fun updatePageCount(bookId: Long, pageCount: Int)

    suspend fun saveProgress(
        bookId: Long,
        pageIndex: Int,
        now: Long,
        chapterUrl: String? = null,
        chapterTitle: String? = null,
    )

    suspend fun addBookmark(bookId: Long, pageIndex: Int, now: Long): Bookmark

    suspend fun deleteBookmark(bookmarkId: Long)

    suspend fun deleteComic(bookId: Long)
}

class RoomComicRepository(
    private val comicDao: ComicDao,
    private val progressDao: ProgressDao,
    private val bookmarkDao: BookmarkDao,
    private val fileStore: ComicFileStore,
    private val transaction: suspend (suspend () -> Unit) -> Unit,
) : ComicRepository {
    override fun observeShelf(): Flow<List<ShelfComic>> = combine(
        comicDao.observeComics(),
        progressDao.observeAll(),
    ) { comics, progress ->
        val byBook = progress.associateBy { it.bookId }
        comics.map { entity -> ShelfComic(entity.toDomain(), byBook[entity.id]?.toDomain()) }
    }

    override fun observeBookmarks(bookId: Long): Flow<List<Bookmark>> =
        bookmarkDao.observeBookmarks(bookId).map { list -> list.map { it.toDomain() } }

    override suspend fun getComic(bookId: Long): Comic? = comicDao.getComic(bookId)?.toDomain()

    override suspend fun getAllComics(): List<Comic> = comicDao.getAll().map { it.toDomain() }

    override suspend fun getAllProgress(): List<ReadingProgress> = progressDao.getAll().map { it.toDomain() }

    override suspend fun getAllBookmarks(): List<Bookmark> = bookmarkDao.getAll().map { it.toDomain() }

    override suspend fun findOnlineComic(sourceId: String, remoteUrl: String): Comic? =
        comicDao.findOnlineComic(sourceId, remoteUrl)?.toDomain()

    override suspend fun getProgress(bookId: Long): ReadingProgress? =
        progressDao.getProgress(bookId)?.toDomain()

    override suspend fun insertComic(comic: Comic): Long {
        var bookId = 0L
        transaction {
            bookId = comicDao.insert(comic.copy(id = 0).toEntity())
        }
        return bookId
    }

    override suspend fun updatePageCount(bookId: Long, pageCount: Int) {
        comicDao.updatePageCount(bookId, pageCount.coerceAtLeast(0))
    }

    override suspend fun saveProgress(
        bookId: Long,
        pageIndex: Int,
        now: Long,
        chapterUrl: String?,
        chapterTitle: String?,
    ) {
        transaction {
            progressDao.upsert(
                ProgressEntity(
                    bookId = bookId,
                    pageIndex = pageIndex.coerceAtLeast(0),
                    updatedAt = now,
                    chapterUrl = chapterUrl,
                    chapterTitle = chapterTitle,
                ),
            )
            comicDao.updateLastReadAt(bookId, now)
        }
    }

    override suspend fun addBookmark(bookId: Long, pageIndex: Int, now: Long): Bookmark {
        val entity = BookmarkEntity(
            bookId = bookId,
            pageIndex = pageIndex.coerceAtLeast(0),
            createdAt = now,
        )
        val id = bookmarkDao.insert(entity)
        return entity.copy(id = id).toDomain()
    }

    override suspend fun deleteBookmark(bookmarkId: Long) {
        bookmarkDao.delete(bookmarkId)
    }

    override suspend fun deleteComic(bookId: Long) {
        val sourcePath = comicDao.getComic(bookId)?.sourcePath
        transaction {
            bookmarkDao.deleteForBook(bookId)
            progressDao.deleteForBook(bookId)
            comicDao.delete(bookId)
        }
        if (sourcePath != null) fileStore.deleteSource(sourcePath)
    }
}
