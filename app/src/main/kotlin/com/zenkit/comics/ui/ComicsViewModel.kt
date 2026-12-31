package com.zenkit.comics.ui

import android.graphics.Bitmap
import android.net.Uri
import android.view.KeyEvent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import com.zenkit.comics.domain.PageSize
import com.zenkit.comics.domain.ReaderSettings
import com.zenkit.comics.domain.ShelfComic
import com.zenkit.comics.domain.ShelfSort
import com.zenkit.comics.domain.ShelfSorter
import com.zenkit.comics.domain.Spread
import com.zenkit.comics.domain.SpreadLayout
import com.zenkit.comics.domain.ThemeMode
import com.zenkit.comics.domain.source.SourceChapter
import com.zenkit.comics.domain.source.SourceComicDetail
import com.zenkit.comics.domain.source.SourceEngine
import com.zenkit.comics.domain.source.SourceImage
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream

data class ShelfUiState(
    val comics: List<ShelfComic> = emptyList(),
    val loaded: Boolean = false,
    val importing: Boolean = false,
    val message: String? = null,
    val query: String = "",
    val totalCount: Int = 0,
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
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _shelf = MutableStateFlow(ShelfUiState())
    val shelf: StateFlow<ShelfUiState> = _shelf.asStateFlow()

    private val searchQuery = MutableStateFlow("")

    private val _openBookId = MutableStateFlow<Long?>(null)
    val openBookId: StateFlow<Long?> = _openBookId.asStateFlow()

    private val _reader = MutableStateFlow(ReaderUiState())
    val reader: StateFlow<ReaderUiState> = _reader.asStateFlow()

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

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { snapshot ->
                _settings.value = snapshot
                recomputeSpreads(snapshot.reader)
            }
        }
        viewModelScope.launch {
            combine(repository.observeShelf(), settingsStore.settings, searchQuery) { comics, snapshot, query ->
                ShelfQuery(comics, snapshot, query)
            }.collect { shelfQuery ->
                val sorted = ShelfSorter.sort(shelfQuery.comics, shelfQuery.settings.shelfSort)
                val filtered = ShelfSorter.search(sorted, shelfQuery.query)
                _shelf.update {
                    it.copy(
                        comics = filtered,
                        loaded = true,
                        query = shelfQuery.query,
                        totalCount = sorted.size,
                    )
                }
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

    fun updateReaderSettings(transform: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch { settingsStore.updateReader(transform) }
    }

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
                        readerSettings.readingMode,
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
            readerSettings.readingMode,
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
                imageLoader.loadPage(bookId, pageIndex, reqW, reqH, materialize = true) {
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
        withContext(Dispatchers.IO) { PageSizeStore.append(book.sourcePath, pageIndex, size) }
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

    /** 预加载当前页附近的页面到位图缓存；重复调用会取消上一次预取任务。在线页最多 3 路并行。 */
    fun preloadPages(indices: List<Int>, reqW: Int, reqH: Int) {
        val state = _reader.value
        if (state.book == null) return
        preloadJob?.cancel()
        preloadJob = viewModelScope.launch {
            val session = onlineSession
            if (session != null && session.bookId == state.bookId) {
                coroutineScope {
                    val semaphore = Semaphore(3)
                    for (index in indices) {
                        launch { semaphore.withPermit { pageBitmap(index, reqW, reqH) } }
                    }
                }
            } else {
                for (index in indices) {
                    pageBitmap(index, reqW, reqH)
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
            readerSettings.readingMode,
            coverAlone = readerSettings.doublePageCover,
        )
        if (spreads != state.spreads) {
            _reader.update { it.copy(spreads = spreads) }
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
        closeSource()
        super.onCleared()
    }

    companion object {
        private const val KEY_OPEN_BOOK = "open_book_id"
    }
}
