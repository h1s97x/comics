package com.zenkit.comics.ui

import android.graphics.Bitmap
import android.net.Uri
import android.view.KeyEvent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenkit.comics.data.BackupImportResult
import com.zenkit.comics.data.BackupReport
import com.zenkit.comics.data.BackupService
import com.zenkit.comics.data.BitmapDecoding
import com.zenkit.comics.data.ComicImporter
import com.zenkit.comics.data.ComicPageSource
import com.zenkit.comics.data.ComicRepository
import com.zenkit.comics.data.ComicScanner
import com.zenkit.comics.data.ImportResult
import com.zenkit.comics.data.PageImageLoader
import com.zenkit.comics.data.PageSizeStore
import com.zenkit.comics.data.SettingsStore
import com.zenkit.comics.data.SourceRepository
import com.zenkit.comics.data.online.OnlinePageCache
import com.zenkit.comics.domain.AppSettings
import com.zenkit.comics.domain.Bookmark
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ComicFormat
import com.zenkit.comics.domain.LayoutPolicy
import com.zenkit.comics.domain.PageSize
import com.zenkit.comics.domain.PreloadTarget
import com.zenkit.comics.domain.ReaderSettings
import com.zenkit.comics.domain.ReadingMode
import com.zenkit.comics.domain.ShelfComic
import com.zenkit.comics.domain.ShelfFilter
import com.zenkit.comics.domain.ShelfSort
import com.zenkit.comics.domain.ShelfSorter
import com.zenkit.comics.domain.Spread
import com.zenkit.comics.domain.SpreadLayout
import com.zenkit.comics.domain.ThemeMode
import com.zenkit.comics.domain.source.SourceChapter
import com.zenkit.comics.domain.source.SourceComicDetail
import com.zenkit.comics.domain.source.SourceDemo
import com.zenkit.comics.domain.source.SourceEngine
import com.zenkit.comics.domain.source.SourceImage
import com.zenkit.comics.domain.source.SourceParseResult
import com.zenkit.comics.domain.source.SourceRule
import com.zenkit.comics.domain.source.SourceRuleParser
import com.zenkit.comics.domain.source.SourceSearchItem
import com.zenkit.comics.domain.source.SourceSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream

data class ShelfUiState(
    val comics: List<ShelfComic> = emptyList(),
    val loaded: Boolean = false,
    val importing: Boolean = false,
    val message: String? = null,
    val query: String = "",
    val filter: ShelfFilter = ShelfFilter.ALL,
    val totalCount: Int = 0,
    val onlineCount: Int = 0,
    val localCount: Int = 0,
    val startedCount: Int = 0,
    val unreadCount: Int = 0,
    /** 已导入的图源数量（含未启用），用于空书架时给出下一步引导。 */
    val sourceCount: Int = 0,
    /** 封面刷新计数：变化时触发书架封面重新加载。 */
    val coverVersion: Int = 0,
)

/** 应用内一级页面路由：书架、图源管理、某图源的在线搜索（含详情）。 */
sealed interface AppRoute {
    data object Shelf : AppRoute

    data object Sources : AppRoute

    data class OnlineSearch(val sourceId: String) : AppRoute
}

/** 图源 JSON 编辑器状态：新建或编辑已有图源。 */
data class SourceEditorState(
    val sourceId: String? = null,
    val title: String = "导入图源",
    val text: String = "",
    val error: String? = null,
    val saving: Boolean = false,
)

data class SourcesUiState(
    val sources: List<SourceSummary> = emptyList(),
    val loaded: Boolean = false,
    val editor: SourceEditorState? = null,
    val demoVisible: Boolean = false,
)

data class OnlineDetailUiState(
    val item: SourceSearchItem,
    val loading: Boolean = true,
    val error: String? = null,
    val detail: SourceComicDetail? = null,
    val onShelf: Boolean = false,
    val bookId: Long? = null,
    val offlineChapters: Set<String> = emptySet(),
)

data class OnlineSearchUiState(
    val sourceId: String = "",
    val sourceName: String = "",
    val query: String = "",
    val searching: Boolean = false,
    val searched: Boolean = false,
    val loadingMore: Boolean = false,
    val results: List<SourceSearchItem> = emptyList(),
    val page: Int = 0,
    val canLoadMore: Boolean = false,
    val error: String? = null,
    val detail: OnlineDetailUiState? = null,
)

/** 整章离线下载进度（以章节地址为 key）。 */
data class ChapterDownloadState(
    val bookId: Long,
    val chapter: SourceChapter,
    val done: Int = 0,
    val total: Int = 0,
    val running: Boolean = true,
    val error: String? = null,
)

/** 在线阅读的上下文：图源、章节列表、当前章节与离线状态。 */
data class OnlineReaderState(
    val sourceId: String,
    val sourceName: String,
    val detailUrl: String,
    val chapters: List<SourceChapter>,
    val chapter: SourceChapter,
    val downloaded: Set<String> = emptySet(),
    val offline: Boolean = false,
)

data class ReaderUiState(
    val bookId: Long = -1L,
    val book: Comic? = null,
    val pages: List<String> = emptyList(),
    val pageSizes: List<PageSize?> = emptyList(),
    val spreads: List<Spread> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val currentPage: Int = 0,
    val bookmarks: List<Bookmark> = emptyList(),
    val online: OnlineReaderState? = null,
    val pageErrors: Map<Int, String> = emptyMap(),
    val pageRetries: Map<Int, Int> = emptyMap(),
)

private data class LoadedReader(
    val comic: Comic,
    val source: ComicPageSource,
    val pageSizes: List<PageSize?>,
    val readerSettings: ReaderSettings,
)

/** 当前在线阅读会话：章节图片列表与离线状态；本地漫画时为 null。 */
private data class OnlineSession(
    val bookId: Long,
    val sourceId: String,
    val detailUrl: String,
    val chapter: SourceChapter,
    val images: List<SourceImage>,
    val offline: Boolean,
    val manifestDetailUrl: String?,
)

private data class ShelfQuery(
    val comics: List<ShelfComic>,
    val settings: AppSettings,
    val query: String,
    val filter: ShelfFilter,
)

class ComicsViewModel(
    private val repository: ComicRepository,
    private val importer: ComicImporter,
    private val settingsStore: SettingsStore,
    private val imageLoader: PageImageLoader,
    private val savedStateHandle: SavedStateHandle,
    private val sourceRepository: SourceRepository,
    private val sourceEngine: SourceEngine,
    private val onlineCache: OnlinePageCache,
    private val backupService: BackupService,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _shelf = MutableStateFlow(ShelfUiState())
    val shelf: StateFlow<ShelfUiState> = _shelf.asStateFlow()

    private val searchQuery = MutableStateFlow("")
    private val shelfFilter = MutableStateFlow(ShelfFilter.ALL)

    /** 当前设备是否处于横屏 / 宽屏方向（由界面根据配置上报），影响单页→双页的自动切换。 */
    private val landscape = MutableStateFlow(false)

    private val _openBookId = MutableStateFlow<Long?>(null)
    val openBookId: StateFlow<Long?> = _openBookId.asStateFlow()

    private val _reader = MutableStateFlow(ReaderUiState())
    val reader: StateFlow<ReaderUiState> = _reader.asStateFlow()

    private val _route = MutableStateFlow<AppRoute>(AppRoute.Shelf)
    val route: StateFlow<AppRoute> = _route.asStateFlow()

    private val _sources = MutableStateFlow(SourcesUiState())
    val sources: StateFlow<SourcesUiState> = _sources.asStateFlow()

    private val _onlineSearch = MutableStateFlow(OnlineSearchUiState())
    val onlineSearch: StateFlow<OnlineSearchUiState> = _onlineSearch.asStateFlow()

    private val _downloads = MutableStateFlow<Map<String, ChapterDownloadState>>(emptyMap())
    val downloads: StateFlow<Map<String, ChapterDownloadState>> = _downloads.asStateFlow()

    /** 音量键翻页请求：+1 下一页，-1 上一页。 */
    private val _turnRequests = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val turnRequests: SharedFlow<Int> = _turnRequests.asSharedFlow()

    private var source: ComicPageSource? = null
    private var sourceBookId: Long = -1L
    private var onlineSession: OnlineSession? = null
    private var readerJob: Job? = null
    private var bookmarkJob: Job? = null
    private var saveJob: Job? = null
    private var preloadJob: Job? = null
    private val downloadJobs = HashMap<String, Job>()
    private val shelfMutex = Mutex()

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { snapshot ->
                _settings.value = snapshot
                recomputeSpreads(snapshot.reader)
            }
        }
        viewModelScope.launch {
            combine(
                repository.observeShelf(),
                settingsStore.settings,
                searchQuery,
                shelfFilter,
            ) { comics, snapshot, query, filter ->
                ShelfQuery(comics, snapshot, query, filter)
            }.collect { shelfQuery ->
                val sorted = ShelfSorter.sort(shelfQuery.comics, shelfQuery.settings.shelfSort)
                val searched = ShelfSorter.search(sorted, shelfQuery.query)
                val visible = ShelfSorter.filter(searched, shelfQuery.filter)
                val started = sorted.count { item -> item.isStarted }
                val online = sorted.count { item -> item.comic.isOnline }
                _shelf.update {
                    it.copy(
                        comics = visible,
                        loaded = true,
                        query = shelfQuery.query,
                        filter = shelfQuery.filter,
                        totalCount = sorted.size,
                        onlineCount = online,
                        localCount = sorted.size - online,
                        startedCount = started,
                        unreadCount = sorted.size - started,
                    )
                }
            }
        }
        viewModelScope.launch {
            sourceRepository.observeSources().collect { list ->
                _sources.update { it.copy(sources = list, loaded = true) }
                _shelf.update { it.copy(sourceCount = list.size) }
            }
        }
        savedStateHandle.get<Long>(KEY_OPEN_BOOK)?.let { bookId ->
            if (bookId > 0) loadReader(bookId)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setShelfSort(sort: ShelfSort) {
        viewModelScope.launch { settingsStore.setShelfSort(sort) }
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setShelfFilter(filter: ShelfFilter) {
        shelfFilter.value = filter
    }

    /** 清空搜索关键字与分组筛选，回到完整书架。 */
    fun clearShelfFilters() {
        searchQuery.value = ""
        shelfFilter.value = ShelfFilter.ALL
    }

    /** 刷新某本漫画的封面：清掉封面内存缓存与磁盘缩略图并通知书架重新加载。 */
    fun refreshCover(comic: Comic) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                imageLoader.evictCover(comic)
            }
            _shelf.update { it.copy(coverVersion = it.coverVersion + 1) }
            showMessage("已刷新《${comic.title}》的封面")
        }
    }

    /** 导出备份 JSON 到用户选定的文件（系统文件选择器）。 */
    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val json = withContext(Dispatchers.IO) {
                runCatching { backupService.exportBackup() }.getOrNull()
            }
            if (json == null) {
                showMessage("导出备份失败：无法读取当前数据")
                return@launch
            }
            val saved = withContext(Dispatchers.IO) { importer.writeText(uri, json) }
            showMessage(if (saved) "备份已导出" else "导出备份失败：无法写入所选文件")
        }
    }

    /** 导入用户选定的备份文件：校验后合并图源、书架、进度与书签，并恢复设置。 */
    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { importer.readText(uri, MAX_BACKUP_BYTES) }
            if (text == null) {
                showMessage("无法读取备份文件：请确认文件为 UTF-8 文本且不超过 8 MB")
                return@launch
            }
            when (val result = backupService.importBackup(text)) {
                is BackupImportResult.Success -> showMessage(importSummary(result.report))
                is BackupImportResult.Failure -> showMessage(result.message)
            }
        }
    }

    private fun importSummary(report: BackupReport): String =
        "已导入备份：图源 ${report.sourcesRestored} 个，新增漫画 ${report.comicsAdded} 本，匹配 ${report.comicsMatched} 本，" +
            "未匹配跳过 ${report.comicsSkipped} 本，进度 ${report.progressRestored} 条，书签 ${report.bookmarksRestored} 条"

    fun updateReaderSettings(transform: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch { settingsStore.updateReader(transform) }
    }

    /** 界面方向变化时调用：横屏下单页模式可自动按双页拼合排版，需要重算翻页单元。 */
    fun setReaderLandscape(value: Boolean) {
        if (landscape.value == value) return
        landscape.value = value
        recomputeSpreads(_settings.value.reader)
    }

    private fun effectiveMode(readerSettings: ReaderSettings): ReadingMode =
        LayoutPolicy.effectiveReadingMode(
            mode = readerSettings.readingMode,
            isLandscape = landscape.value,
            landscapeDoublePage = readerSettings.landscapeDoublePage,
        )

    /** 处理音量键翻页；返回 true 表示按键已被消费（不再调节音量）。 */
    fun handleVolumeKey(keyCode: Int): Boolean {
        if (!_settings.value.reader.volumeKeys) return false
        if (_openBookId.value == null || _reader.value.book == null) return false
        val delta = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> 1
            KeyEvent.KEYCODE_VOLUME_UP -> -1
            else -> return false
        }
        return _turnRequests.tryEmit(delta)
    }

    fun consumeMessage() {
        _shelf.update { it.copy(message = null) }
    }

    fun importTree(uri: Uri) = runImport { importer.importTree(uri) }

    fun importArchive(uri: Uri) = runImport { importer.importArchive(uri) }

    private fun runImport(block: suspend () -> ImportResult) {
        if (_shelf.value.importing) return
        _shelf.update { it.copy(importing = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ImportResult.Failure("导入失败：${e.message ?: "未知错误"}")
                }
            }
            _shelf.update { it.copy(importing = false) }
            when (result) {
                is ImportResult.Success -> showMessage("已导入《${result.title}》，共 ${result.pageCount} 页")
                is ImportResult.Failure -> showMessage(result.message)
            }
        }
    }

    fun openReader(bookId: Long) {
        savedStateHandle[KEY_OPEN_BOOK] = bookId
        loadReader(bookId)
    }

    /** 在线漫画切换章节：保留当前书籍，重新加载指定章节。 */
    fun switchChapter(chapterUrl: String) {
        val state = _reader.value
        if (state.online == null || state.book == null) return
        loadReader(state.bookId, forcedChapterUrl = chapterUrl)
    }

    private fun loadReader(bookId: Long, forcedChapterUrl: String? = null) {
        _openBookId.value = bookId
        readerJob?.cancel()
        bookmarkJob?.cancel()
        saveJob?.cancel()
        preloadJob?.cancel()
        closeSource()
        onlineSession = null
        _reader.value = ReaderUiState(bookId = bookId, loading = true)
        readerJob = viewModelScope.launch {
            val comicResult = withContext(Dispatchers.IO) {
                runCatching { repository.getComic(bookId) ?: error("漫画不存在或已被删除") }
            }
            val comic = comicResult.getOrElse { error ->
                if (_openBookId.value == bookId) {
                    _reader.value = ReaderUiState(
                        bookId = bookId,
                        loading = false,
                        error = error.message ?: "无法打开漫画",
                    )
                }
                return@launch
            }
            if (comic.format == ComicFormat.ONLINE) {
                loadOnlineReader(comic, forcedChapterUrl)
                return@launch
            }
            var opened: ComicPageSource? = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val src = ComicScanner.open(comic).also { opened = it }
                    val pages = src.pages
                    if (pages.isEmpty()) error("没有可显示的页面")
                    val sizes = loadPageSizes(comic, src, pages.size)
                    val snapshot = settingsStore.settings.first()
                    LoadedReader(comic, src, sizes, snapshot.reader)
                }
            }
            result.fold(
                onSuccess = { loaded ->
                    if (_openBookId.value != bookId) {
                        runCatching { loaded.source.close() }
                        return@fold
                    }
                    source = loaded.source
                    sourceBookId = bookId
                    val pages = loaded.source.pages
                    val progress = runCatching { repository.getProgress(bookId) }.getOrNull()
                    val startPage = (progress?.pageIndex ?: 0).coerceIn(0, pages.lastIndex)
                    val readerSettings = loaded.readerSettings
                    val spreads = SpreadLayout.build(
                        pages.size,
                        loaded.pageSizes,
                        effectiveMode(readerSettings),
                        coverAlone = readerSettings.doublePageCover,
                    )
                    _reader.value = ReaderUiState(
                        bookId = bookId,
                        book = loaded.comic,
                        pages = pages,
                        pageSizes = loaded.pageSizes,
                        spreads = spreads,
                        loading = false,
                        currentPage = startPage,
                    )
                    saveProgressNow(bookId, startPage)
                    bookmarkJob = viewModelScope.launch {
                        repository.observeBookmarks(bookId).collect { list ->
                            _reader.update { it.copy(bookmarks = list) }
                        }
                    }
                },
                onFailure = { error ->
                    runCatching { opened?.close() }
                    if (_openBookId.value == bookId) {
                        _reader.value = ReaderUiState(
                            bookId = bookId,
                            loading = false,
                            error = error.message ?: "无法打开漫画",
                        )
                    }
                },
            )
        }
    }

    /**
     * 加载在线阅读：
     * 1. 章节列表优先联网刷新并保存快照，失败或为空时回退本地快照；
     * 2. 图片列表优先使用完整的离线清单，否则联网获取并回退已有清单；
     * 3. 所有失败都转成中文错误态，不会崩溃。
     */
    private suspend fun loadOnlineReader(comic: Comic, forcedChapterUrl: String?) {
        val bookId = comic.id
        val sourceId = comic.sourceId
        val detailUrl = comic.remoteUrl
        if (sourceId == null || detailUrl == null) {
            failReader(bookId, "在线漫画信息不完整，请重新从图源打开")
            return
        }
        val rule = runCatching { sourceRepository.getSource(sourceId) }.getOrNull()
        if (rule == null) {
            failReader(bookId, "图源不存在或已被删除，请重新导入该图源后再试")
            return
        }
        if (_openBookId.value != bookId) return
        val timestamp = now()
        var fetchedDetail: SourceComicDetail? = null
        var detailError: String? = null
        try {
            fetchedDetail = withContext(Dispatchers.IO) {
                sourceEngine.detail(
                    rule = rule,
                    url = detailUrl,
                    fallbackTitle = comic.title,
                    fallbackAuthor = comic.author,
                    fallbackCover = comic.coverUrl,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            detailError = e.message ?: "网络请求失败"
        }
        if (_openBookId.value != bookId) return
        val freshDetail = fetchedDetail
        if (freshDetail != null && freshDetail.chapters.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                runCatching { onlineCache.saveChaptersSnapshot(bookId, freshDetail, timestamp) }
            }
        }
        val snapshot = withContext(Dispatchers.IO) {
            runCatching { onlineCache.loadChaptersSnapshot(bookId) }.getOrNull()
        }
        val chapters = freshDetail?.chapters?.takeIf { it.isNotEmpty() } ?: snapshot?.chapters.orEmpty()
        if (chapters.isEmpty()) {
            val reason = detailError ?: if (freshDetail != null) "页面里没有找到章节列表" else null
            failReader(bookId, reason?.let { "加载章节失败：$it" } ?: "没有找到章节")
            return
        }
        val progress = runCatching { repository.getProgress(bookId) }.getOrNull()
        val chapter = chapters.firstOrNull { it.url == forcedChapterUrl }
            ?: chapters.firstOrNull { it.url == progress?.chapterUrl }
            ?: chapters.first()
        val manifest = withContext(Dispatchers.IO) {
            runCatching { onlineCache.loadChapterManifest(bookId, chapter.url) }.getOrNull()
        }
        val offline = withContext(Dispatchers.IO) {
            runCatching { onlineCache.isChapterOffline(bookId, chapter.url) }.getOrDefault(false)
        }
        var images: List<SourceImage> = emptyList()
        var pagesError: String? = null
        if (offline && manifest != null && manifest.images.isNotEmpty()) {
            images = manifest.images
        } else {
            try {
                images = withContext(Dispatchers.IO) { sourceEngine.pages(rule, chapter.url, detailUrl) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pagesError = e.message ?: "网络请求失败"
            }
            if (images.isEmpty()) {
                val fallback = manifest?.images.orEmpty()
                if (fallback.isNotEmpty()) {
                    images = fallback
                    pagesError = null
                }
            }
        }
        if (_openBookId.value != bookId) return
        if (images.isEmpty()) {
            val reason = pagesError ?: "本章没有找到图片"
            failReader(bookId, "加载章节图片失败：$reason")
            return
        }
        val downloaded = withContext(Dispatchers.IO) {
            runCatching { onlineCache.offlineChapterUrls(bookId, chapters.map { it.url }) }.getOrDefault(emptySet())
        }
        onlineSession = OnlineSession(
            bookId = bookId,
            sourceId = sourceId,
            detailUrl = detailUrl,
            chapter = chapter,
            images = images,
            offline = offline,
            manifestDetailUrl = manifest?.detailUrl,
        )
        val readerSettings = settingsStore.settings.first().reader
        val pageSizes = List<PageSize?>(images.size) { null }
        val spreads = SpreadLayout.build(
            images.size,
            pageSizes,
            effectiveMode(readerSettings),
            coverAlone = readerSettings.doublePageCover,
        )
        if (_openBookId.value != bookId) return
        _reader.value = ReaderUiState(
            bookId = bookId,
            book = comic,
            pages = images.map { it.url },
            pageSizes = pageSizes,
            spreads = spreads,
            loading = false,
            currentPage = 0,
            online = OnlineReaderState(
                sourceId = sourceId,
                sourceName = rule.name,
                detailUrl = detailUrl,
                chapters = chapters,
                chapter = chapter,
                downloaded = downloaded,
                offline = offline,
            ),
        )
        if (comic.pageCount != images.size) {
            withContext(Dispatchers.IO) { runCatching { repository.updatePageCount(bookId, images.size) } }
        }
        saveProgressNow(bookId, 0, chapter.url, chapter.title)
        bookmarkJob = viewModelScope.launch {
            repository.observeBookmarks(bookId).collect { list ->
                _reader.update { it.copy(bookmarks = list) }
            }
        }
    }

    private fun failReader(bookId: Long, message: String) {
        if (_openBookId.value != bookId) return
        _reader.value = ReaderUiState(bookId = bookId, loading = false, error = message)
    }

    /**
     * 页面尺寸：优先复用磁盘缓存（sizes.v1）。可随机访问的来源（目录 / ZIP / EPUB）补齐缺失项并落盘；
     * 顺序解压来源（RAR / 7Z）不预先解压全本，缺失尺寸等页面真正解码时再记录。
     */
    private fun loadPageSizes(comic: Comic, src: ComicPageSource, pageCount: Int): List<PageSize?> {
        val cached = PageSizeStore.load(comic.sourcePath)
        val sizes = MutableList<PageSize?>(pageCount) { cached[it] }
        if (!comic.format.randomAccess) return sizes
        for (idx in 0 until pageCount) {
            if (sizes[idx] != null) continue
            val bounds = runCatching { BitmapDecoding.decodeBounds { src.openPage(idx) } }.getOrNull() ?: continue
            sizes[idx] = bounds
            PageSizeStore.append(comic.sourcePath, idx, bounds)
        }
        return sizes
    }

    /** 阅读页出错后重试。 */
    fun retryOpen() {
        val state = _reader.value
        if (state.bookId > 0) loadReader(state.bookId)
    }

    fun closeReader() {
        persistProgressNow()
        savedStateHandle.remove<Long>(KEY_OPEN_BOOK)
        readerJob?.cancel()
        bookmarkJob?.cancel()
        saveJob?.cancel()
        preloadJob?.cancel()
        closeSource()
        onlineSession = null
        _openBookId.value = null
        _reader.value = ReaderUiState()
    }

    fun onPageChanged(page: Int) {
        val state = _reader.value
        if (state.book == null || state.loading) return
        val clamped = page.coerceIn(0, (state.pages.size - 1).coerceAtLeast(0))
        if (state.currentPage != clamped) {
            _reader.update { it.copy(currentPage = clamped) }
        }
        saveJob?.cancel()
        val chapter = state.online?.chapter
        saveJob = viewModelScope.launch {
            delay(200)
            runCatching {
                repository.saveProgress(state.bookId, clamped, now(), chapterUrl = chapter?.url, chapterTitle = chapter?.title)
            }
        }
    }

    /** Activity 进入后台或退出阅读页时立即写入进度。 */
    fun flushProgress() {
        if (_reader.value.book != null) persistProgressNow()
    }

    private fun persistProgressNow() {
        val state = _reader.value
        if (state.book == null || state.loading || state.bookId < 0) return
        val page = state.currentPage
        val chapter = state.online?.chapter
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            runCatching {
                repository.saveProgress(state.bookId, page, now(), chapterUrl = chapter?.url, chapterTitle = chapter?.title)
            }
        }
    }

    private fun saveProgressNow(bookId: Long, page: Int, chapterUrl: String? = null, chapterTitle: String? = null) {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            runCatching { repository.saveProgress(bookId, page, now(), chapterUrl = chapterUrl, chapterTitle = chapterTitle) }
        }
    }

    fun toggleBookmark(page: Int) {
        val state = _reader.value
        if (state.book == null || state.loading) return
        val clamped = page.coerceIn(0, (state.pages.size - 1).coerceAtLeast(0))
        viewModelScope.launch {
            runCatching {
                val existing = state.bookmarks.firstOrNull { it.pageIndex == clamped }
                if (existing != null) {
                    repository.deleteBookmark(existing.id)
                } else {
                    repository.addBookmark(state.bookId, clamped, System.currentTimeMillis())
                }
            }
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch { runCatching { repository.deleteBookmark(bookmarkId) } }
    }

    fun deleteComic(comic: Comic) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    repository.deleteComic(comic.id)
                    if (comic.format == ComicFormat.ONLINE) onlineCache.deleteBook(comic.id)
                }
            }
                .onSuccess {
                    imageLoader.evictBook(comic.id)
                    imageLoader.evictCover(comic)
                    showMessage("已删除《${comic.title}》")
                }
                .onFailure { showMessage("删除失败：${it.message ?: "未知错误"}") }
        }
    }

    suspend fun pageBitmap(pageIndex: Int, reqW: Int, reqH: Int): Bitmap? {
        val state = _reader.value
        val book = state.book ?: return null
        if (pageIndex !in state.pages.indices) return null
        val session = onlineSession
        if (session != null && session.bookId == state.bookId) {
            return onlinePageBitmap(state.bookId, session, pageIndex, reqW, reqH)
        }
        val src = source ?: return null
        if (state.bookId != sourceBookId) return null
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                imageLoader.loadPage(
                    bookId = state.bookId,
                    pageIndex = pageIndex,
                    reqW = reqW,
                    reqH = reqH,
                    materialize = src.materializeOnOpen,
                    crop = _settings.value.reader.cropMargins,
                ) { src.openPage(pageIndex) }
            }.getOrNull()
        } ?: return null
        recordPageSize(book, pageIndex, loaded.size)
        return loaded.bitmap
    }

    /** 在线页面：先读磁盘缓存（未命中则联网下载并落盘），再按目标尺寸解码；失败记录错误态供界面显示与重试。 */
    private suspend fun onlinePageBitmap(
        bookId: Long,
        session: OnlineSession,
        pageIndex: Int,
        reqW: Int,
        reqH: Int,
    ): Bitmap? {
        val image = session.images.getOrNull(pageIndex) ?: return null
        try {
            val loaded = withContext(Dispatchers.IO) {
                val bytes = onlineCache.loadImage(bookId, image)
                imageLoader.loadPage(
                    bookId = bookId,
                    pageIndex = pageIndex,
                    reqW = reqW,
                    reqH = reqH,
                    materialize = true,
                    crop = _settings.value.reader.cropMargins,
                ) {
                    ByteArrayInputStream(bytes)
                }
            }
            if (loaded == null) {
                markPageError(bookId, pageIndex, "第 ${pageIndex + 1} 页图片无法解码")
                return null
            }
            clearPageError(bookId, pageIndex)
            recordPageSize(_reader.value.book ?: return loaded.bitmap, pageIndex, loaded.size)
            return loaded.bitmap
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            markPageError(bookId, pageIndex, "第 ${pageIndex + 1} 页图片加载失败：${e.message ?: "未知错误"}")
            return null
        }
    }

    private fun markPageError(bookId: Long, pageIndex: Int, message: String) {
        _reader.update { current ->
            if (current.bookId != bookId || current.pageErrors[pageIndex] == message) {
                current
            } else {
                current.copy(pageErrors = current.pageErrors + (pageIndex to message))
            }
        }
    }

    private fun clearPageError(bookId: Long, pageIndex: Int) {
        _reader.update { current ->
            if (current.bookId != bookId || pageIndex !in current.pageErrors) {
                current
            } else {
                current.copy(pageErrors = current.pageErrors - pageIndex)
            }
        }
    }

    /** 远程图片页重试：清除错误并触发该页重新加载（界面通过 retryKey 重新请求）。 */
    fun retryPage(pageIndex: Int) {
        val state = _reader.value
        if (state.book == null || state.loading) return
        _reader.update { current ->
            current.copy(
                pageErrors = current.pageErrors - pageIndex,
                pageRetries = current.pageRetries + (pageIndex to ((current.pageRetries[pageIndex] ?: 0) + 1)),
            )
        }
        val session = onlineSession ?: return
        if (session.bookId != state.bookId) return
        val chapter = state.online?.chapter
        saveProgressNow(state.bookId, state.currentPage, chapter?.url, chapter?.title)
    }

    /** 懒加载来源首次解码后补记页面宽高：更新内存状态、落盘并按需重算双页拼合。 */
    private suspend fun recordPageSize(book: Comic, pageIndex: Int, size: PageSize?) {
        if (size == null) return
        if (_reader.value.pageSizes.getOrNull(pageIndex) != null) return
        _reader.update { current ->
            if (current.bookId != book.id || pageIndex !in current.pageSizes.indices || current.pageSizes[pageIndex] != null) {
                current
            } else {
                current.copy(pageSizes = current.pageSizes.toMutableList().also { it[pageIndex] = size })
            }
        }
        if (book.format != ComicFormat.ONLINE) {
            withContext(Dispatchers.IO) { PageSizeStore.append(book.sourcePath, pageIndex, size) }
        }
        recomputeSpreads(_settings.value.reader)
    }

    suspend fun coverBitmap(book: Comic, reqW: Int, reqH: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (book.format == ComicFormat.ONLINE) {
            onlineCoverBitmap(book, reqW, reqH)
        } else {
            runCatching { imageLoader.loadCover(book, reqW, reqH) { ComicScanner.open(it) } }.getOrNull()
        }
    }

    /** 在线封面：经图源请求头/Referer 读取共享磁盘缓存，再按封面尺寸解码；失败返回 null 由界面显示占位。 */
    private suspend fun onlineCoverBitmap(book: Comic, reqW: Int, reqH: Int): Bitmap? {
        val coverUrl = book.coverUrl?.takeIf { it.isNotBlank() } ?: return null
        val sourceId = book.sourceId ?: return null
        return runCatching {
            val rule = sourceRepository.getSource(sourceId) ?: return@runCatching null
            val image = sourceEngine.coverImage(rule, book.remoteUrl, coverUrl)
            val bytes = onlineCache.loadSharedImage(image)
            imageLoader.loadCoverBytes(book.id, reqW, reqH) { ByteArrayInputStream(bytes) }
        }.getOrNull()
    }

    /**
     * 预加载当前页附近的页面到位图缓存；重复调用会取消上一次预取任务。
     * 解码宽度按目标是否属于双页单元取半屏或整屏，避免预取尺寸与展示尺寸不一致导致重复解码。
     * 在线页最多 3 路并行。
     */
    fun preloadPages(targets: List<PreloadTarget>, fullWidth: Int, fullHeight: Int) {
        val state = _reader.value
        if (state.book == null) return
        preloadJob?.cancel()
        if (targets.isEmpty()) return
        preloadJob = viewModelScope.launch {
            val session = onlineSession
            if (session != null && session.bookId == state.bookId) {
                coroutineScope {
                    val semaphore = Semaphore(3)
                    for (target in targets) {
                        val width = if (target.halfWidth) fullWidth / 2 else fullWidth
                        launch { semaphore.withPermit { pageBitmap(target.pageIndex, width, fullHeight) } }
                    }
                }
            } else {
                for (target in targets) {
                    val width = if (target.halfWidth) fullWidth / 2 else fullWidth
                    pageBitmap(target.pageIndex, width, fullHeight)
                }
            }
        }
    }

    private fun recomputeSpreads(readerSettings: ReaderSettings) {
        val state = _reader.value
        if (state.loading || state.book == null) return
        val spreads = SpreadLayout.build(
            state.pages.size,
            state.pageSizes,
            effectiveMode(readerSettings),
            coverAlone = readerSettings.doublePageCover,
        )
        if (spreads != state.spreads) {
            _reader.update { it.copy(spreads = spreads) }
        }
    }

    // ---------- 图源管理 ----------

    fun openSources() {
        _route.value = AppRoute.Sources
    }

    fun closeSources() {
        _route.value = AppRoute.Shelf
    }

    /** 从系统文件选择器导入图源 JSON：读取上限 64 KB，校验失败时打开编辑器并带上错误原因。 */
    fun importSourceFile(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { importer.readText(uri, MAX_SOURCE_BYTES) }
            if (text.isNullOrBlank()) {
                showMessage("无法读取文件：请确认是 UTF-8 编码的 JSON 文本，且不超过 64 KB")
                return@launch
            }
            when (val parsed = SourceRuleParser.parse(text)) {
                is SourceParseResult.Valid -> persistSource(parsed.rule, text, fromEditor = false)
                is SourceParseResult.Invalid -> {
                    _sources.update {
                        it.copy(
                            editor = SourceEditorState(
                                title = "导入图源",
                                text = text,
                                error = parsed.errors.joinToString("\n"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun openEditorNew() {
        _sources.update { it.copy(editor = SourceEditorState(title = "粘贴 JSON 导入图源", text = "")) }
    }

    fun openEditorExisting(id: String) {
        viewModelScope.launch {
            val stored = runCatching { sourceRepository.getStoredSource(id) }.getOrNull() ?: return@launch
            _sources.update {
                it.copy(
                    editor = SourceEditorState(
                        sourceId = stored.summary.id,
                        title = "编辑图源「${stored.summary.name}」",
                        text = stored.ruleJson,
                    ),
                )
            }
        }
    }

    fun updateEditorText(text: String) {
        _sources.update { current ->
            val editor = current.editor ?: return@update current
            current.copy(editor = editor.copy(text = text, error = null))
        }
    }

    fun closeEditor() {
        _sources.update { current -> if (current.editor?.saving == true) current else current.copy(editor = null) }
    }

    fun submitEditor() {
        val editor = _sources.value.editor ?: return
        if (editor.saving) return
        if (editor.text.isBlank()) {
            _sources.update { current -> current.copy(editor = editor.copy(error = "请粘贴图源 JSON 或从文件导入")) }
            return
        }
        _sources.update { current -> current.copy(editor = editor.copy(saving = true, error = null)) }
        viewModelScope.launch {
            when (val parsed = SourceRuleParser.parse(editor.text)) {
                is SourceParseResult.Valid -> persistSource(parsed.rule, editor.text, fromEditor = true)
                is SourceParseResult.Invalid -> {
                    _sources.update { current ->
                        val active = current.editor ?: return@update current
                        current.copy(editor = active.copy(saving = false, error = parsed.errors.joinToString("\n")))
                    }
                }
            }
        }
    }

    private suspend fun persistSource(rule: SourceRule, raw: String, fromEditor: Boolean) {
        val existed = runCatching { sourceRepository.getStoredSource(rule.id) }.getOrNull() != null
        val result = runCatching { withContext(Dispatchers.IO) { sourceRepository.saveSource(rule, raw, now()) } }
        result.fold(
            onSuccess = {
                _sources.update { it.copy(editor = null) }
                showMessage(if (existed) "已更新图源「${rule.name}」" else "已导入图源「${rule.name}」")
            },
            onFailure = { error ->
                val message = "保存失败：${error.message ?: "未知错误"}"
                _sources.update { current ->
                    if (fromEditor) {
                        val active = current.editor ?: return@update current
                        current.copy(editor = active.copy(saving = false, error = message))
                    } else {
                        current
                    }
                }
                showMessage(message)
            },
        )
    }

    fun deleteSource(id: String) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { sourceRepository.deleteSource(id) } }
                .onSuccess {
                    if (_onlineSearch.value.sourceId == id) closeSources()
                    showMessage("已删除图源")
                }
                .onFailure { showMessage("删除失败：${it.message ?: "未知错误"}") }
        }
    }

    fun setSourceEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { sourceRepository.setEnabled(id, enabled, now()) } }
                .onFailure { showMessage("操作失败：${it.message ?: "未知错误"}") }
        }
    }

    fun showDemoTemplate() {
        _sources.update { it.copy(demoVisible = true) }
    }

    fun closeDemoTemplate() {
        _sources.update { it.copy(demoVisible = false) }
    }

    fun newFromTemplate() {
        _sources.update {
            it.copy(
                demoVisible = false,
                editor = SourceEditorState(title = "用示例模板新建图源", text = SourceDemo.TEMPLATE_JSON),
            )
        }
    }

    // ---------- 在线搜索与详情 ----------

    fun openOnlineSearch(sourceId: String) {
        val summary = _sources.value.sources.firstOrNull { it.id == sourceId }
        if (summary == null || !summary.enabled) {
            showMessage("请先启用该图源")
            return
        }
        _onlineSearch.value = OnlineSearchUiState(sourceId = summary.id, sourceName = summary.name)
        _route.value = AppRoute.OnlineSearch(sourceId)
    }

    fun closeOnlineSearch() {
        _onlineSearch.value = OnlineSearchUiState()
        _route.value = AppRoute.Sources
    }

    fun setOnlineQuery(query: String) {
        _onlineSearch.update { it.copy(query = query) }
    }

    fun submitOnlineSearch() {
        val state = _onlineSearch.value
        if (state.searching) return
        val keyword = state.query.trim()
        if (keyword.isEmpty()) {
            _onlineSearch.update { it.copy(error = "请输入要搜索的漫画名或作者") }
            return
        }
        val sourceId = state.sourceId
        val summary = _sources.value.sources.firstOrNull { it.id == sourceId }
        if (summary == null || !summary.enabled) {
            _onlineSearch.update { it.copy(error = "图源不存在或已禁用，请返回「图源」启用后再试") }
            return
        }
        _onlineSearch.update {
            it.copy(
                searching = true,
                searched = false,
                loadingMore = false,
                results = emptyList(),
                page = 0,
                canLoadMore = false,
                error = null,
                detail = null,
            )
        }
        viewModelScope.launch {
            val fetched = withContext(Dispatchers.IO) {
                runCatching {
                    val rule = sourceRepository.getSource(sourceId) ?: error("图源不存在或规则已损坏")
                    val items = sourceEngine.search(rule, keyword, page = 1)
                    rule to items
                }
            }
            if (_onlineSearch.value.sourceId != sourceId) return@launch
            fetched.fold(
                onSuccess = { (rule, items) ->
                    _onlineSearch.update {
                        it.copy(
                            searching = false,
                            searched = true,
                            results = items,
                            page = 1,
                            canLoadMore = hasSearchPagination(rule) && items.isNotEmpty() && 1 < MAX_SEARCH_PAGES,
                            error = if (items.isEmpty()) "没有找到相关漫画，换个关键词或换一个图源试试" else null,
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _onlineSearch.update {
                        it.copy(searching = false, searched = true, error = "搜索失败：${error.message ?: "网络请求失败"}")
                    }
                },
            )
        }
    }

    fun loadMoreOnlineSearch() {
        val state = _onlineSearch.value
        if (state.loadingMore || state.searching || !state.canLoadMore) return
        val sourceId = state.sourceId
        val keyword = state.query.trim()
        val nextPage = state.page + 1
        _onlineSearch.update { it.copy(loadingMore = true, error = null) }
        viewModelScope.launch {
            val fetched = withContext(Dispatchers.IO) {
                runCatching {
                    val rule = sourceRepository.getSource(sourceId) ?: error("图源不存在或规则已损坏")
                    val items = sourceEngine.search(rule, keyword, page = nextPage)
                    rule to items
                }
            }
            if (_onlineSearch.value.sourceId != sourceId) return@launch
            fetched.fold(
                onSuccess = { (rule, items) ->
                    _onlineSearch.update { current ->
                        val known = current.results.map { it.url }.toSet()
                        val merged = current.results + items.filter { it.url !in known }
                        current.copy(
                            loadingMore = false,
                            results = merged,
                            page = nextPage,
                            canLoadMore = hasSearchPagination(rule) && items.isNotEmpty() && nextPage < MAX_SEARCH_PAGES && merged.size < MAX_SEARCH_RESULTS,
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _onlineSearch.update { it.copy(loadingMore = false, error = "加载更多失败：${error.message ?: "网络请求失败"}") }
                },
            )
        }
    }

    private fun hasSearchPagination(rule: SourceRule): Boolean =
        rule.search.url.contains("{page}") || rule.search.body?.contains("{page}") == true

    fun openOnlineDetail(item: SourceSearchItem) {
        val state = _onlineSearch.value
        val sourceId = state.sourceId
        _onlineSearch.update { it.copy(detail = OnlineDetailUiState(item = item, loading = true), error = null) }
        viewModelScope.launch {
            val fetched = withContext(Dispatchers.IO) {
                runCatching {
                    val rule = sourceRepository.getSource(sourceId) ?: error("图源不存在或规则已损坏")
                    sourceEngine.detail(
                        rule = rule,
                        url = item.url,
                        fallbackTitle = item.title,
                        fallbackAuthor = item.author,
                        fallbackCover = item.coverUrl,
                    )
                }
            }
            if (_onlineSearch.value.detail?.item?.url != item.url) return@launch
            fetched.fold(
                onSuccess = { detail ->
                    val existing = runCatching { repository.findOnlineComic(sourceId, item.url) }.getOrNull()
                    val offline = if (existing != null) {
                        withContext(Dispatchers.IO) {
                            runCatching { onlineCache.offlineChapterUrls(existing.id, detail.chapters.map { it.url }) }
                                .getOrDefault(emptySet())
                        }
                    } else {
                        emptySet()
                    }
                    if (_onlineSearch.value.detail?.item?.url != item.url) return@launch
                    _onlineSearch.update { current ->
                        val active = current.detail ?: return@update current
                        current.copy(
                            detail = active.copy(
                                loading = false,
                                error = null,
                                detail = detail,
                                onShelf = existing != null,
                                bookId = existing?.id,
                                offlineChapters = offline,
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    if (_onlineSearch.value.detail?.item?.url != item.url) return@launch
                    _onlineSearch.update { current ->
                        val active = current.detail ?: return@update current
                        current.copy(
                            detail = active.copy(loading = false, error = "加载详情失败：${error.message ?: "网络请求失败"}"),
                        )
                    }
                },
            )
        }
    }

    fun closeOnlineDetail() {
        _onlineSearch.update { it.copy(detail = null) }
    }

    // ---------- 书架收录、开始阅读与整章离线下载 ----------

    /** 把在线漫画加入书架（按图源 + 详情地址去重），返回已入库的漫画。 */
    private suspend fun ensureOnlineComic(sourceId: String, item: SourceSearchItem, detail: SourceComicDetail): Comic =
        shelfMutex.withLock {
            repository.findOnlineComic(sourceId, item.url)?.let { return@withLock it }
            val comic = Comic(
                id = 0L,
                title = detail.title.ifBlank { item.title },
                author = detail.author ?: item.author,
                format = ComicFormat.ONLINE,
                sourcePath = "",
                coverKey = null,
                pageCount = 0,
                importedAt = now(),
                lastReadAt = null,
                sourceId = sourceId,
                remoteUrl = item.url,
                coverUrl = detail.coverUrl ?: item.coverUrl,
            )
            val newId = withContext(Dispatchers.IO) { repository.insertComic(comic) }
            withContext(Dispatchers.IO) { runCatching { onlineCache.saveChaptersSnapshot(newId, detail, now()) } }
            repository.getComic(newId) ?: comic.copy(id = newId)
        }

    fun addToShelfFromDetail() {
        val state = _onlineSearch.value
        val active = state.detail ?: return
        val detail = active.detail ?: return
        if (active.onShelf) {
            showMessage("这本漫画已在书架中")
            return
        }
        viewModelScope.launch {
            val result = runCatching { ensureOnlineComic(state.sourceId, active.item, detail) }
            result.fold(
                onSuccess = { comic ->
                    _onlineSearch.update { current ->
                        val d = current.detail ?: return@update current
                        if (d.item.url != active.item.url) return@update current
                        current.copy(detail = d.copy(onShelf = true, bookId = comic.id))
                    }
                    showMessage("已加入书架：《${comic.title}》")
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    showMessage("加入书架失败：${error.message ?: "未知错误"}")
                },
            )
        }
    }

    /** 从详情页打开章节：先加入书架并保存章节快照，再进入阅读。 */
    fun openOnlineChapter(chapterUrl: String) {
        val state = _onlineSearch.value
        val active = state.detail ?: return
        val detail = active.detail ?: return
        if (active.loading) return
        if (detail.chapters.none { it.url == chapterUrl }) return
        viewModelScope.launch {
            val result = runCatching { ensureOnlineComic(state.sourceId, active.item, detail) }
            val comic = result.getOrElse { error ->
                if (error is CancellationException) throw error
                showMessage("无法加入书架：${error.message ?: "未知错误"}")
                return@launch
            }
            _onlineSearch.update { current ->
                val d = current.detail ?: return@update current
                if (d.item.url != active.item.url) return@update current
                current.copy(detail = d.copy(onShelf = true, bookId = comic.id))
            }
            savedStateHandle[KEY_OPEN_BOOK] = comic.id
            loadReader(comic.id, forcedChapterUrl = chapterUrl)
        }
    }

    /** 阅读页里下载当前打开的图源的某一章到本地缓存。 */
    fun downloadChapterFromReader(chapterUrl: String) {
        val state = _reader.value
        val online = state.online ?: return
        val chapter = online.chapters.firstOrNull { it.url == chapterUrl } ?: return
        startDownload(state.bookId, online.sourceId, online.detailUrl, chapter)
    }

    /** 详情页里下载某一章：必要时先把漫画加入书架。 */
    fun downloadChapterFromDetail(chapterUrl: String) {
        val state = _onlineSearch.value
        val active = state.detail ?: return
        val detail = active.detail ?: return
        val chapter = detail.chapters.firstOrNull { it.url == chapterUrl } ?: return
        if (_downloads.value[chapterUrl]?.running == true) return
        viewModelScope.launch {
            val result = runCatching { ensureOnlineComic(state.sourceId, active.item, detail) }
            val comic = result.getOrElse { error ->
                if (error is CancellationException) throw error
                showMessage("无法加入书架：${error.message ?: "未知错误"}")
                return@launch
            }
            _onlineSearch.update { current ->
                val d = current.detail ?: return@update current
                if (d.item.url != active.item.url) return@update current
                current.copy(detail = d.copy(onShelf = true, bookId = comic.id))
            }
            startDownload(comic.id, state.sourceId, active.item.url, chapter)
        }
    }

    private fun startDownload(bookId: Long, sourceId: String, detailUrl: String, chapter: SourceChapter) {
        val key = chapter.url
        if (_downloads.value[key]?.running == true) return
        downloadJobs[key]?.cancel()
        _downloads.update {
            it + (key to ChapterDownloadState(bookId = bookId, chapter = chapter, running = true))
        }
        downloadJobs[key] = viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val rule = sourceRepository.getSource(sourceId) ?: error("图源不存在或已被删除")
                    val manifest = onlineCache.loadChapterManifest(bookId, key)
                    val images = manifest?.images?.takeIf { it.isNotEmpty() }
                        ?: sourceEngine.pages(rule, key, detailUrl)
                    if (images.isEmpty()) error("本章没有找到图片")
                    _downloads.update { current ->
                        current[key]?.let { current + (key to it.copy(total = images.size)) } ?: current
                    }
                    val count = onlineCache.downloadImages(bookId, images, concurrency = 4) { done, total ->
                        _downloads.update { current ->
                            current[key]?.let { current + (key to it.copy(done = done, total = total)) } ?: current
                        }
                    }
                    onlineCache.saveChapterManifest(bookId, chapter, detailUrl, images, now())
                    count
                }
            }
            outcome.fold(
                onSuccess = { count ->
                    _downloads.update { current ->
                        current[key]?.let {
                            current + (key to it.copy(done = count, total = count, running = false, error = null))
                        } ?: current
                    }
                    showMessage("《${chapter.title}》已下载 $count 页，可离线阅读")
                    syncOfflineState(bookId)
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    val message = error.message ?: "未知错误"
                    _downloads.update { current ->
                        current[key]?.let { current + (key to it.copy(running = false, error = message)) } ?: current
                    }
                    showMessage("下载失败：$message")
                },
            )
        }
    }

    /** 删除某章的离线缓存（阅读页目录里调用）。 */
    fun deleteOfflineChapter(chapterUrl: String) {
        val state = _reader.value
        val online = state.online ?: return
        val bookId = state.bookId
        if (_downloads.value[chapterUrl]?.running == true) {
            showMessage("该章正在下载，请稍后再删除")
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { onlineCache.removeChapter(bookId, chapterUrl) } }
            val downloaded = withContext(Dispatchers.IO) {
                runCatching { onlineCache.offlineChapterUrls(bookId, online.chapters.map { it.url }) }.getOrDefault(emptySet())
            }
            _reader.update { current ->
                if (current.bookId == bookId && current.online != null) {
                    current.copy(online = current.online.copy(downloaded = downloaded))
                } else {
                    current
                }
            }
            showMessage("已删除离线章节")
        }
    }

    /** 下载完成后刷新阅读页与详情页的离线标记。 */
    private suspend fun syncOfflineState(bookId: Long) {
        val reader = _reader.value
        val online = reader.online
        if (online != null && reader.bookId == bookId) {
            val downloaded = withContext(Dispatchers.IO) {
                runCatching { onlineCache.offlineChapterUrls(bookId, online.chapters.map { it.url }) }.getOrDefault(emptySet())
            }
            _reader.update { current ->
                if (current.bookId == bookId && current.online != null) {
                    current.copy(online = current.online.copy(downloaded = downloaded))
                } else {
                    current
                }
            }
        }
        val search = _onlineSearch.value
        val active = search.detail
        val detail = active?.detail
        if (active != null && detail != null && active.bookId == bookId) {
            val offline = withContext(Dispatchers.IO) {
                runCatching { onlineCache.offlineChapterUrls(bookId, detail.chapters.map { it.url }) }.getOrDefault(emptySet())
            }
            _onlineSearch.update { current ->
                val d = current.detail ?: return@update current
                if (d.item.url != active.item.url) return@update current
                current.copy(detail = d.copy(offlineChapters = offline))
            }
        }
    }

    /** 搜索/详情页的远程封面（共享磁盘缓存 + 内存缓存）；失败返回 null 由界面显示占位。 */
    suspend fun remoteCoverBitmap(sourceId: String, url: String?, reqW: Int, reqH: Int): Bitmap? {
        val coverUrl = url?.takeIf { it.isNotBlank() } ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val rule = sourceRepository.getSource(sourceId) ?: return@runCatching null
                val image = sourceEngine.coverImage(rule, null, coverUrl)
                val bytes = onlineCache.loadSharedImage(image)
                imageLoader.loadExternal("$sourceId:$coverUrl", reqW, reqH) { ByteArrayInputStream(bytes) }
            }.getOrNull()
        }
    }

    private fun closeSource() {
        runCatching { source?.close() }
        source = null
        sourceBookId = -1L
    }

    private fun showMessage(text: String) {
        _shelf.update { it.copy(message = text) }
    }

    override fun onCleared() {
        downloadJobs.values.forEach { it.cancel() }
        downloadJobs.clear()
        closeSource()
        super.onCleared()
    }

    companion object {
        private const val KEY_OPEN_BOOK = "open_book_id"
        private const val MAX_SOURCE_BYTES = 64 * 1024
        private const val MAX_BACKUP_BYTES = 8 * 1024 * 1024
        private const val MAX_SEARCH_PAGES = 10
        private const val MAX_SEARCH_RESULTS = 200
    }
}
