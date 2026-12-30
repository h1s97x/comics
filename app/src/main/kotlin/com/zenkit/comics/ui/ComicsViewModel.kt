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
import com.zenkit.comics.domain.AppSettings
import com.zenkit.comics.domain.Bookmark
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.PageSize
import com.zenkit.comics.domain.ReaderSettings
import com.zenkit.comics.domain.ShelfComic
import com.zenkit.comics.domain.ShelfSort
import com.zenkit.comics.domain.ShelfSorter
import com.zenkit.comics.domain.Spread
import com.zenkit.comics.domain.SpreadLayout
import com.zenkit.comics.domain.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.withContext

data class ShelfUiState(
    val comics: List<ShelfComic> = emptyList(),
    val loaded: Boolean = false,
    val importing: Boolean = false,
    val message: String? = null,
    val query: String = "",
    val totalCount: Int = 0,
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
)

private data class LoadedReader(
    val comic: Comic,
    val source: ComicPageSource,
    val pageSizes: List<PageSize?>,
    val readerSettings: ReaderSettings,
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

    private fun loadReader(bookId: Long) {
        _openBookId.value = bookId
        readerJob?.cancel()
        bookmarkJob?.cancel()
        saveJob?.cancel()
        preloadJob?.cancel()
        closeSource()
        _reader.value = ReaderUiState(bookId = bookId, loading = true)
        readerJob = viewModelScope.launch {
            var opened: ComicPageSource? = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val comic = repository.getComic(bookId) ?: error("漫画不存在或已被删除")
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
        saveJob = viewModelScope.launch {
            delay(200)
            runCatching { repository.saveProgress(state.bookId, clamped, System.currentTimeMillis()) }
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
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            runCatching { repository.saveProgress(state.bookId, page, System.currentTimeMillis()) }
        }
    }

    private fun saveProgressNow(bookId: Long, page: Int) {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            runCatching { repository.saveProgress(bookId, page, System.currentTimeMillis()) }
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
            runCatching { withContext(Dispatchers.IO) { repository.deleteComic(comic.id) } }
                .onSuccess {
                    imageLoader.evictBook(comic.id)
                    showMessage("已删除《${comic.title}》")
                }
                .onFailure { showMessage("删除失败：${it.message ?: "未知错误"}") }
        }
    }

    suspend fun pageBitmap(pageIndex: Int, reqW: Int, reqH: Int): Bitmap? {
        val state = _reader.value
        val src = source ?: return null
        val book = state.book ?: return null
        if (state.bookId != sourceBookId) return null
        if (pageIndex !in state.pages.indices) return null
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
        runCatching { imageLoader.loadCover(book, reqW, reqH) { ComicScanner.open(it) } }.getOrNull()
    }

    /** 预加载当前页附近的页面到位图缓存；重复调用会取消上一次预取任务。 */
    fun preloadPages(indices: List<Int>, reqW: Int, reqH: Int) {
        if (_reader.value.book == null) return
        preloadJob?.cancel()
        preloadJob = viewModelScope.launch {
            for (index in indices) {
                pageBitmap(index, reqW, reqH)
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
