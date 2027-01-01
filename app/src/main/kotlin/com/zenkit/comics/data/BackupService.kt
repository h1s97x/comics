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
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ComicFormat
import com.zenkit.comics.domain.source.SourceSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 备份读写设置所需的网关：读当前设置、整组覆盖写入。 */
interface BackupSettingsGateway {
    suspend fun current(): AppSettings

    suspend fun replace(settings: AppSettings)
}

/** 导入备份的结果统计。 */
data class BackupReport(
    val sourcesRestored: Int,
    val comicsAdded: Int,
    val comicsMatched: Int,
    val comicsSkipped: Int,
    val progressRestored: Int,
    val bookmarksRestored: Int,
)

sealed interface BackupImportResult {
    data class Success(val report: BackupReport) : BackupImportResult

    data class Failure(val message: String) : BackupImportResult
}

/**
 * 数据备份导出与导入：
 * - 导出：读取设置、图源、书架条目、阅读进度与书签，打包为带版本号与 SHA-256 校验的 JSON 文本；
 * - 导入：校验通过后恢复设置与图源，书架的在线漫画按「图源 + 详情地址」匹配或新增，
 *   本地漫画文件不进备份，只在已有同标题 / 格式 / 页数的本地漫画时关联进度与书签；
 *   进度按更新时间较新者胜出，书签按页去重，未匹配的本地条目跳过并计入报告。
 */
class BackupService(
    private val repository: ComicRepository,
    private val settingsGateway: BackupSettingsGateway,
    private val sourceRepository: SourceRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun exportBackup(): String = withContext(Dispatchers.IO) {
        val settings = settingsGateway.current()
        val sources = sourceRepository.getAllStoredSources().map { stored ->
            BackupSource(
                id = stored.summary.id,
                name = stored.summary.name,
                version = stored.summary.version,
                description = stored.summary.description,
                enabled = stored.summary.enabled,
                ruleJson = stored.ruleJson,
                importedAt = stored.summary.importedAt,
                updatedAt = stored.summary.updatedAt,
            )
        }
        val comics = repository.getAllComics().sortedBy { it.id }
        val indexById = comics.mapIndexed { index, comic -> comic.id to index }.toMap()
        val progress = repository.getAllProgress()
            .mapNotNull { item ->
                indexById[item.bookId]?.let { index ->
                    BackupProgress(
                        comicIndex = index,
                        pageIndex = item.pageIndex,
                        updatedAt = item.updatedAt,
                        chapterUrl = item.chapterUrl,
                        chapterTitle = item.chapterTitle,
                    )
                }
            }
            .sortedWith(compareBy<BackupProgress> { it.comicIndex }.thenBy { it.pageIndex })
        val bookmarks = repository.getAllBookmarks()
            .mapNotNull { item ->
                indexById[item.bookId]?.let { index ->
                    BackupBookmark(comicIndex = index, pageIndex = item.pageIndex, createdAt = item.createdAt)
                }
            }
            .sortedWith(compareBy<BackupBookmark> { it.comicIndex }.thenBy { it.pageIndex }.thenBy { it.createdAt })
        val snapshot = BackupSnapshot(
            settings = BackupSettings(
                themeMode = settings.themeMode,
                shelfSort = settings.shelfSort,
                reader = settings.reader,
            ),
            sources = sources,
            comics = comics.map { comic ->
                BackupComic(
                    title = comic.title,
                    author = comic.author,
                    format = comic.format,
                    coverKey = comic.coverKey,
                    pageCount = comic.pageCount,
                    importedAt = comic.importedAt,
                    lastReadAt = comic.lastReadAt,
                    sourceId = comic.sourceId,
                    remoteUrl = comic.remoteUrl,
                    coverUrl = comic.coverUrl,
                )
            },
            progress = progress,
            bookmarks = bookmarks,
        )
        BackupCodec.encode(snapshot, now())
    }

    suspend fun importBackup(text: String): BackupImportResult = withContext(Dispatchers.IO) {
        val snapshot = when (val decoded = BackupCodec.decode(text)) {
            is BackupDecodeResult.Invalid -> return@withContext BackupImportResult.Failure(decoded.message)
            is BackupDecodeResult.Valid -> decoded.snapshot
        }
        try {
            BackupImportResult.Success(apply(snapshot))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BackupImportResult.Failure("导入备份失败：${e.message ?: "未知错误"}")
        }
    }

    private suspend fun apply(snapshot: BackupSnapshot): BackupReport {
        settingsGateway.replace(
            AppSettings(
                themeMode = snapshot.settings.themeMode,
                shelfSort = snapshot.settings.shelfSort,
                reader = snapshot.settings.reader,
            ),
        )
        var sourcesRestored = 0
        snapshot.sources.forEach { source ->
            sourceRepository.restoreSource(
                StoredSource(
                    summary = SourceSummary(
                        id = source.id,
                        name = source.name,
                        version = source.version,
                        description = source.description,
                        enabled = source.enabled,
                        importedAt = source.importedAt,
                        updatedAt = source.updatedAt,
                    ),
                    ruleJson = source.ruleJson,
                ),
            )
            sourcesRestored++
        }
        val existing = repository.getAllComics()
        val bookIdByIndex = ArrayList<Long?>(snapshot.comics.size)
        var comicsAdded = 0
        var comicsMatched = 0
        var comicsSkipped = 0
        snapshot.comics.forEach { comic ->
            if (comic.format == ComicFormat.ONLINE) {
                val sourceId = comic.sourceId.orEmpty()
                val remoteUrl = comic.remoteUrl.orEmpty()
                val existingOnline = repository.findOnlineComic(sourceId, remoteUrl)
                if (existingOnline != null) {
                    bookIdByIndex.add(existingOnline.id)
                    comicsMatched++
                } else {
                    val bookId = repository.insertComic(
                        Comic(
                            id = 0L,
                            title = comic.title,
                            author = comic.author,
                            format = ComicFormat.ONLINE,
                            sourcePath = "",
                            coverKey = comic.coverKey,
                            pageCount = comic.pageCount,
                            importedAt = comic.importedAt,
                            lastReadAt = comic.lastReadAt,
                            sourceId = sourceId,
                            remoteUrl = remoteUrl,
                            coverUrl = comic.coverUrl,
                        ),
                    )
                    bookIdByIndex.add(bookId)
                    comicsAdded++
                }
            } else {
                val local = existing.firstOrNull { item ->
                    !item.isOnline &&
                        item.format == comic.format &&
                        item.title == comic.title &&
                        item.pageCount == comic.pageCount
                }
                if (local != null) {
                    bookIdByIndex.add(local.id)
                    comicsMatched++
                } else {
                    bookIdByIndex.add(null)
                    comicsSkipped++
                }
            }
        }
        var progressRestored = 0
        snapshot.progress.forEach { item ->
            val bookId = bookIdByIndex.getOrNull(item.comicIndex) ?: return@forEach
            val current = repository.getProgress(bookId)
            if (current == null || item.updatedAt > current.updatedAt) {
                repository.saveProgress(bookId, item.pageIndex, item.updatedAt, item.chapterUrl, item.chapterTitle)
                progressRestored++
            }
        }
        val bookmarkPages = repository.getAllBookmarks()
            .groupBy { it.bookId }
            .mapValues { (_, list) -> list.map { it.pageIndex }.toMutableSet() }
            .toMutableMap()
        var bookmarksRestored = 0
        snapshot.bookmarks.forEach { item ->
            val bookId = bookIdByIndex.getOrNull(item.comicIndex) ?: return@forEach
            val pages = bookmarkPages.getOrPut(bookId) { mutableSetOf() }
            if (pages.add(item.pageIndex)) {
                repository.addBookmark(bookId, item.pageIndex, item.createdAt)
                bookmarksRestored++
            }
        }
        return BackupReport(
            sourcesRestored = sourcesRestored,
            comicsAdded = comicsAdded,
            comicsMatched = comicsMatched,
            comicsSkipped = comicsSkipped,
            progressRestored = progressRestored,
            bookmarksRestored = bookmarksRestored,
        )
    }
}
