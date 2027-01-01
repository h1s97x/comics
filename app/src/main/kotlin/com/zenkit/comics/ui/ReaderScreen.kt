package com.zenkit.comics.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.zenkit.comics.domain.Bookmark
import com.zenkit.comics.domain.LayoutPolicy
import com.zenkit.comics.domain.PageProgress
import com.zenkit.comics.domain.PageRotation
import com.zenkit.comics.domain.ReaderBackground
import com.zenkit.comics.domain.ReaderSettings
import com.zenkit.comics.domain.ReadingDirection
import com.zenkit.comics.domain.ReadingMode
import com.zenkit.comics.domain.SpreadLayout
import com.zenkit.comics.ui.components.CircleIconButton
import com.zenkit.comics.ui.components.ComicsIcon
import com.zenkit.comics.ui.components.ComicsIconKind
import com.zenkit.comics.ui.components.ComicsSlider
import com.zenkit.comics.ui.components.GroupLabel
import com.zenkit.comics.ui.components.OptionRow
import com.zenkit.comics.ui.components.PillActionButton
import com.zenkit.comics.ui.components.SectionCard
import com.zenkit.comics.ui.components.StatusPill
import com.zenkit.comics.ui.components.ToggleRow
import com.zenkit.comics.ui.components.WebtoonPage
import com.zenkit.comics.ui.components.ZoomablePage
import com.zenkit.comics.ui.theme.ComicsMotion
import com.zenkit.comics.ui.theme.ComicsShapes
import com.zenkit.comics.ui.theme.ComicsSpacing
import com.zenkit.comics.ui.theme.LocalComicsPalette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun ReaderScreen(
    viewModel: ComicsViewModel,
    state: ReaderUiState,
    settings: ReaderSettings,
    onBack: () -> Unit,
    downloads: Map<String, ChapterDownloadState> = emptyMap(),
) {
    // 阅读器控制层仅在书籍已打开时渲染；错误与加载态不显示设置面板。
    val background = Color(settings.background.argb)
    val configuration = LocalConfiguration.current
    val landscape = LayoutPolicy.isLandscape(
        configuration.screenWidthDp.toFloat(),
        configuration.screenHeightDp.toFloat(),
    )
    LaunchedEffect(landscape) { viewModel.setReaderLandscape(landscape) }
    var chromeVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var jumpPage by remember { mutableStateOf<Int?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    // 当前阅读器注册的翻页回调（音量键翻页用），页面切换模式或退出时清空。
    val turner = remember { mutableStateOf<((Int) -> Unit)?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.turnRequests.collect { delta -> turner.value?.invoke(delta) }
    }

    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }
    DisposableEffect(view, settings.keepScreenOn, state.book) {
        view.keepScreenOn = settings.keepScreenOn && state.book != null
        onDispose { view.keepScreenOn = false }
    }
    // 沉浸式：进入阅读后隐藏系统状态栏与导航栏，从屏幕边缘滑动可临时呼出；退出阅读时恢复。
    val readingBook = state.book != null && state.error == null
    DisposableEffect(activity, view, readingBook) {
        val window = activity?.window
        if (window != null && readingBook) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                WindowCompat.getInsetsController(window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        } else {
            onDispose { }
        }
    }
    LaunchedEffect(settings.readingMode) { zoomed = false }
    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        when {
            state.error != null -> ReaderError(
                message = state.error,
                background = background,
                onRetry = { viewModel.retryOpen() },
                onBack = onBack,
            )

            state.loading || state.book == null -> Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.75f),
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "正在打开漫画…",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }

            else -> {
                val toggleChrome = { chromeVisible = !chromeVisible }
                when (settings.readingMode) {
                    ReadingMode.SCROLL -> ScrollReader(
                        viewModel = viewModel,
                        state = state,
                        settings = settings,
                        jumpPage = jumpPage,
                        onJumpHandled = { jumpPage = null },
                        zoomed = zoomed,
                        onZoomChanged = { zoomed = it },
                        onToggleChrome = toggleChrome,
                        onTurnerReady = { turner.value = it },
                        modifier = Modifier.fillMaxSize(),
                    )

                    else -> PagedReader(
                        viewModel = viewModel,
                        state = state,
                        settings = settings,
                        jumpPage = jumpPage,
                        onJumpHandled = { jumpPage = null },
                        zoomed = zoomed,
                        onZoomChanged = { zoomed = it },
                        onToggleChrome = toggleChrome,
                        onTurnerReady = { turner.value = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // 亮度压暗层：不修改系统亮度，仅叠加半透明黑色遮罩（位于页面之上、工具栏之下）。
                val dim = (1f - settings.brightness) * 0.75f
                if (dim > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = dim)),
                    )
                }

                AnimatedVisibility(
                    visible = chromeVisible,
                    enter = fadeIn(tween(ComicsMotion.FAST)) +
                        slideInVertically(tween(ComicsMotion.MEDIUM, easing = ComicsMotion.Easing)) { -it },
                    exit = fadeOut(tween(ComicsMotion.FAST)) +
                        slideOutVertically(tween(ComicsMotion.MEDIUM, easing = ComicsMotion.Easing)) { -it },
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    ReaderTopBar(
                        state = state,
                        settings = settings,
                        onBack = onBack,
                        onToggleBookmark = { viewModel.toggleBookmark(state.currentPage) },
                        onOpenChapters = { showChapters = true },
                        onOpenSettings = {
                            chromeVisible = true
                            showSettings = true
                        },
                    )
                }
                AnimatedVisibility(
                    visible = chromeVisible,
                    enter = fadeIn(tween(ComicsMotion.FAST)) +
                        slideInVertically(tween(ComicsMotion.MEDIUM, easing = ComicsMotion.Easing)) { it },
                    exit = fadeOut(tween(ComicsMotion.FAST)) +
                        slideOutVertically(tween(ComicsMotion.MEDIUM, easing = ComicsMotion.Easing)) { it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    ReaderBottomBar(
                        state = state,
                        settings = settings,
                        downloads = downloads,
                        onOpenBookmarks = { showBookmarks = true },
                        onOpenChapters = { showChapters = true },
                        onDownloadCurrent = { state.online?.let { viewModel.downloadChapterFromReader(it.chapter.url) } },
                        onJump = { page ->
                            jumpPage = page
                            zoomed = false
                        },
                    )
                }

                val online = state.online
                if (online != null) {
                    ChapterDrawer(
                        visible = showChapters,
                        online = online,
                        downloads = downloads,
                        onSwitch = { url ->
                            showChapters = false
                            viewModel.switchChapter(url)
                        },
                        onDownload = { url -> viewModel.downloadChapterFromReader(url) },
                        onDeleteOffline = { url -> viewModel.deleteOfflineChapter(url) },
                        onDismiss = { showChapters = false },
                    )
                }

                ReaderSettingsSheet(
                    visible = showSettings,
                    settings = settings,
                    onUpdate = { transform -> viewModel.updateReaderSettings(transform) },
                    onDismiss = { showSettings = false },
                )

                if (showBookmarks) {
                    BookmarksDialog(
                        bookmarks = state.bookmarks,
                        onJump = { page ->
                            jumpPage = page
                            zoomed = false
                            showBookmarks = false
                        },
                        onDelete = { id -> viewModel.deleteBookmark(id) },
                        onDismiss = { showBookmarks = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun PagedReader(
    viewModel: ComicsViewModel,
    state: ReaderUiState,
    settings: ReaderSettings,
    jumpPage: Int?,
    onJumpHandled: () -> Unit,
    zoomed: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onToggleChrome: () -> Unit,
    onTurnerReady: (((Int) -> Unit)?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spreads = state.spreads
    if (spreads.isEmpty()) return
    val background = Color(settings.background.argb)
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceAtLeast(1)
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }.coerceAtLeast(1)
    val scope = rememberCoroutineScope()

    key(spreads, settings.readingMode) {
        val initialSpread = remember {
            SpreadLayout.spreadIndexOfPage(spreads, state.currentPage).coerceIn(0, spreads.lastIndex)
        }
        val pagerState = rememberPagerState(initialPage = initialSpread, pageCount = { spreads.size })

        DisposableEffect(pagerState, spreads, onTurnerReady) {
            onTurnerReady { delta ->
                val target = (pagerState.currentPage + delta).coerceIn(0, spreads.lastIndex)
                if (target != pagerState.currentPage) {
                    scope.launch { pagerState.animateScrollToPage(target) }
                }
            }
            onDispose { onTurnerReady(null) }
        }

        LaunchedEffect(pagerState, spreads, settings.direction) {
            snapshotFlow { pagerState.currentPage }.collect { index ->
                val spread = spreads.getOrNull(index) ?: return@collect
                viewModel.onPageChanged(spread.pages.min())
                val order = SpreadLayout.displayOrder(spread, settings.direction)
                val reqW = if (order.size <= 1) screenWidthPx else screenWidthPx / 2
                val neighbors = listOfNotNull(
                    spreads.getOrNull(index + 1),
                    spreads.getOrNull(index + 2),
                    spreads.getOrNull(index - 1),
                )
                viewModel.preloadPages(
                    neighbors.flatMap { SpreadLayout.displayOrder(it, settings.direction) },
                    reqW,
                    screenHeightPx,
                )
            }
        }
        LaunchedEffect(jumpPage) {
            val target = jumpPage ?: return@LaunchedEffect
            val index = SpreadLayout.spreadIndexOfPage(spreads, target).coerceIn(0, spreads.lastIndex)
            pagerState.scrollToPage(index)
            onJumpHandled()
        }

        HorizontalPager(
            state = pagerState,
            modifier = modifier,
            reverseLayout = settings.direction == ReadingDirection.RTL,
            userScrollEnabled = !zoomed,
        ) { pageIndex ->
            val spread = spreads.getOrNull(pageIndex) ?: return@HorizontalPager
            val order = SpreadLayout.displayOrder(spread, settings.direction)
            val reqW = if (order.size <= 1) screenWidthPx else screenWidthPx / 2
            val goPrev: () -> Unit = {
                scope.launch {
                    if (pagerState.currentPage > 0) pagerState.animateScrollToPage(pagerState.currentPage - 1)
                }
            }
            val goNext: () -> Unit = {
                scope.launch {
                    if (pagerState.currentPage < spreads.lastIndex) {
                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(if (order.size > 1) 2.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                order.forEach { page ->
                    ZoomablePage(
                        viewModel = viewModel,
                        pageIndex = page,
                        reqW = reqW,
                        reqH = screenHeightPx,
                        background = background,
                        onTapLeft = if (settings.direction == ReadingDirection.RTL) goNext else goPrev,
                        onTapRight = if (settings.direction == ReadingDirection.RTL) goPrev else goNext,
                        onTapCenter = onToggleChrome,
                        onZoomChanged = onZoomChanged,
                        errorMessage = state.pageErrors[page],
                        retryKey = state.pageRetries[page] ?: 0,
                        onRetry = { viewModel.retryPage(page) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        pageRotation = settings.pageRotation,
                        cropMargins = settings.cropMargins,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScrollReader(
    viewModel: ComicsViewModel,
    state: ReaderUiState,
    settings: ReaderSettings,
    jumpPage: Int?,
    onJumpHandled: () -> Unit,
    zoomed: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onToggleChrome: () -> Unit,
    onTurnerReady: (((Int) -> Unit)?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pages = state.pages
    if (pages.isEmpty()) return
    val background = Color(settings.background.argb)
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceAtLeast(1)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = state.currentPage.coerceIn(0, pages.lastIndex),
    )

    DisposableEffect(listState, pages, onTurnerReady) {
        onTurnerReady { delta ->
            val from = listState.firstVisibleItemIndex.coerceIn(0, pages.lastIndex)
            val target = (from + delta).coerceIn(0, pages.lastIndex)
            if (target != from) {
                scope.launch { listState.animateScrollToItem(target) }
            }
        }
        onDispose { onTurnerReady(null) }
    }

    LaunchedEffect(listState, pages) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
            val page = index.coerceIn(0, pages.lastIndex)
            viewModel.onPageChanged(page)
            val preload = listOf(page + 1, page + 2, page + 3, page - 1).filter { it in pages.indices && it != page }
            viewModel.preloadPages(preload, screenWidthPx, 0)
        }
    }
    LaunchedEffect(jumpPage) {
        val target = jumpPage ?: return@LaunchedEffect
        listState.scrollToItem(target.coerceIn(0, pages.lastIndex))
        onJumpHandled()
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (settings.webtoonGap) 12.dp else 0.dp),
        userScrollEnabled = !zoomed,
    ) {
        itemsIndexed(pages, key = { index, _ -> index }) { index, _ ->
            val size = state.pageSizes.getOrNull(index)
            val aspect = if (size != null && size.height > 0) {
                size.width.toFloat() / size.height.toFloat()
            } else {
                0.72f
            }
            WebtoonPage(
                viewModel = viewModel,
                pageIndex = index,
                aspectRatio = aspect,
                reqW = screenWidthPx,
                background = background,
                onTapCenter = onToggleChrome,
                onZoomChanged = onZoomChanged,
                errorMessage = state.pageErrors[index],
                retryKey = state.pageRetries[index] ?: 0,
                onRetry = { viewModel.retryPage(index) },
                pageRotation = settings.pageRotation,
                cropMargins = settings.cropMargins,
            )
        }
    }
}

@Composable
private fun ReaderTopBar(
    state: ReaderUiState,
    settings: ReaderSettings,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenChapters: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalComicsPalette.current
    val book = state.book ?: return
    val bookmarked = state.bookmarks.any { it.pageIndex == state.currentPage }
    val subtitle = buildString {
        val online = state.online
        if (online != null) {
            append(online.sourceName)
            append(" · ")
            append(online.chapter.title)
            if (online.offline) append(" · 已离线")
        } else {
            val author = book.author?.takeIf { it.isNotBlank() }
            if (author != null) {
                append(author)
                append(" · ")
            }
            append(book.format.label)
        }
        append(" · ")
        append(settings.readingMode.label)
        if (settings.readingMode != ReadingMode.SCROLL) {
            append(" · ")
            append(settings.direction.label)
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xC2000000),
                    0.62f to Color(0x59000000),
                    1f to Color.Transparent,
                ),
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = ComicsSpacing.xs, end = ComicsSpacing.xs, top = ComicsSpacing.xs, bottom = 26.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ReaderGlassButton(
                icon = ComicsIconKind.Back,
                label = "返回书架",
                onClick = onBack,
            )
            Spacer(modifier = Modifier.width(ComicsSpacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(ComicsSpacing.xs))
            if (state.online != null) {
                ReaderGlassButton(
                    icon = ComicsIconKind.Chapters,
                    label = "目录",
                    onClick = onOpenChapters,
                )
                Spacer(modifier = Modifier.width(ComicsSpacing.xs))
            }
            ReaderGlassButton(
                icon = if (bookmarked) ComicsIconKind.BookmarkFilled else ComicsIconKind.Bookmark,
                label = if (bookmarked) "取消当前页书签" else "为当前页添加书签",
                tint = if (bookmarked) palette.accent else Color.White,
                onClick = onToggleBookmark,
            )
            Spacer(modifier = Modifier.width(ComicsSpacing.xs))
            ReaderGlassButton(
                icon = ComicsIconKind.Settings,
                label = "阅读设置",
                onClick = onOpenSettings,
            )
        }
    }
}

@Composable
private fun ReaderBottomBar(
    state: ReaderUiState,
    settings: ReaderSettings,
    downloads: Map<String, ChapterDownloadState>,
    onOpenBookmarks: () -> Unit,
    onOpenChapters: () -> Unit,
    onDownloadCurrent: () -> Unit,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.28f to Color(0x8C000000),
                    1f to Color(0xD9000000),
                ),
            )
            .navigationBarsPadding()
            .padding(start = ComicsSpacing.lg, end = ComicsSpacing.lg, top = 34.dp, bottom = ComicsSpacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val previewPage = scrubbing?.roundToInt()?.coerceIn(0, state.pages.lastIndex)
            Text(
                text = if (previewPage != null) "跳到第 ${previewPage + 1} / ${state.pages.size} 页" else pageLabel(state, settings),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            val online = state.online
            if (online != null) {
                val download = downloads[online.chapter.url]
                val downloaded = online.chapter.url in online.downloaded
                val label = when {
                    download?.running == true -> if (download.total > 0) "下载中 ${download.done}/${download.total}" else "下载中…"
                    downloaded -> "已离线"
                    else -> "下载本章"
                }
                ReaderBarPill(
                    icon = ComicsIconKind.Download,
                    label = label,
                    onClick = { if (downloaded || download?.running == true) onOpenChapters() else onDownloadCurrent() },
                )
                Spacer(modifier = Modifier.width(ComicsSpacing.xs))
            }
            ReaderBarPill(
                icon = ComicsIconKind.Bookmark,
                label = "书签 ${state.bookmarks.size}",
                onClick = onOpenBookmarks,
            )
        }
        if (state.pages.size > 1) {
            Spacer(modifier = Modifier.height(ComicsSpacing.xxs))
            ComicsSlider(
                value = scrubbing ?: state.currentPage.toFloat(),
                onValueChange = { value -> scrubbing = value },
                onValueChangeFinished = {
                    val target = (scrubbing ?: state.currentPage.toFloat())
                        .roundToInt()
                        .coerceIn(0, state.pages.lastIndex)
                    scrubbing = null
                    if (target != state.currentPage) onJump(target)
                },
                valueRange = 0f..state.pages.lastIndex.toFloat(),
                onDark = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun pageLabel(state: ReaderUiState, settings: ReaderSettings): String {
    val total = state.pages.size
    if (total == 0) return ""
    val current = state.currentPage.coerceIn(0, total - 1)
    val percent = PageProgress.percentText(PageProgress.percent(current, total))
    return if (settings.readingMode == ReadingMode.SCROLL) {
        "第 ${current + 1} / $total 页 · $percent"
    } else {
        val spread = state.spreads.getOrNull(SpreadLayout.spreadIndexOfPage(state.spreads, state.currentPage))
        if (spread != null && spread.pages.size > 1) {
            val first = spread.pages.min() + 1
            val last = spread.pages.max() + 1
            "第 $first–$last / $total 页 · $percent"
        } else {
            "第 ${current + 1} / $total 页 · $percent"
        }
    }
}

@Composable
private fun ReaderGlassButton(
    icon: ComicsIconKind,
    label: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
) {
    CircleIconButton(
        icon = icon,
        label = label,
        onClick = onClick,
        size = 40.dp,
        container = Color.White.copy(alpha = 0.14f),
        tint = tint,
        bordered = false,
    )
}

@Composable
private fun ReaderBarPill(
    icon: ComicsIconKind,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(ComicsShapes.Pill)
            .background(Color.White.copy(alpha = 0.16f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), ComicsShapes.Pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ComicsIcon(
            kind = icon,
            contentDescription = null,
            tint = Color.White,
            size = 14.dp,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            maxLines = 1,
        )
    }
}

/** 目录抽屉：从右侧滑入，列出章节、当前章节高亮，并支持切换、下载与删除离线缓存。 */
@Composable
private fun BoxScope.ChapterDrawer(
    visible: Boolean,
    online: OnlineReaderState,
    downloads: Map<String, ChapterDownloadState>,
    onSwitch: (String) -> Unit,
    onDownload: (String) -> Unit,
    onDeleteOffline: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(ComicsMotion.MEDIUM)),
        exit = fadeOut(tween(ComicsMotion.MEDIUM)),
        modifier = Modifier.matchParentSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
    }
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(ComicsMotion.MEDIUM, easing = ComicsMotion.Easing)) { it },
        exit = slideOutHorizontally(tween(ComicsMotion.MEDIUM, easing = ComicsMotion.Easing)) { it },
        modifier = Modifier.align(Alignment.CenterEnd),
    ) {
        val offlineCount = online.chapters.count { it.url in online.downloaded }
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp))
                .background(palette.surface)
                .windowInsetsPadding(WindowInsets.systemBars),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = ComicsSpacing.lg, end = ComicsSpacing.sm, top = ComicsSpacing.md, bottom = ComicsSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "目录",
                        style = MaterialTheme.typography.headlineSmall,
                        color = palette.text,
                    )
                    Text(
                        text = "共 ${online.chapters.size} 章" + if (offlineCount > 0) " · 已离线 $offlineCount 章" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                    )
                }
                CircleIconButton(
                    icon = ComicsIconKind.Close,
                    label = "关闭目录",
                    onClick = onDismiss,
                    size = 38.dp,
                )
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(
                    start = ComicsSpacing.sm,
                    end = ComicsSpacing.sm,
                    bottom = ComicsSpacing.sm,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(online.chapters, key = { it.url }) { chapter ->
                    val isCurrent = chapter.url == online.chapter.url
                    val download = downloads[chapter.url]
                    val offline = chapter.url in online.downloaded
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ComicsShapes.Control)
                            .background(if (isCurrent) palette.accentSoft else Color.Transparent)
                            .clickable(enabled = !isCurrent) { onSwitch(chapter.url) }
                            .padding(start = ComicsSpacing.sm, end = ComicsSpacing.xs, top = ComicsSpacing.xs, bottom = ComicsSpacing.xs),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = chapter.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isCurrent) palette.onAccentSoft else palette.text,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val group = chapter.group?.takeIf { it.isNotBlank() }
                                if (isCurrent || group != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 2.dp),
                                    ) {
                                        if (isCurrent) {
                                            StatusPill(
                                                text = "当前",
                                                foreground = palette.onAccent,
                                                background = palette.accent,
                                            )
                                            if (group != null) Spacer(modifier = Modifier.width(6.dp))
                                        }
                                        if (group != null) {
                                            Text(
                                                text = group,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isCurrent) palette.onAccentSoft else palette.muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                            when {
                                download?.running == true -> Text(
                                    text = if (download.total > 0) "${download.done}/${download.total}" else "准备中",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = ComicsSpacing.xs),
                                )
                                offline -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill(
                                        text = "已离线",
                                        foreground = palette.onSuccessSoft,
                                        background = palette.successSoft,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .clickable { onDeleteOffline(chapter.url) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ComicsIcon(
                                            kind = ComicsIconKind.Trash,
                                            contentDescription = "删除该章离线缓存",
                                            tint = palette.danger,
                                            size = 16.dp,
                                        )
                                    }
                                }
                                else -> SmallActionPill(
                                    label = if (download?.error != null) "重试" else "下载",
                                    onClick = { onDownload(chapter.url) },
                                )
                            }
                        }
                        if (download?.error != null && !download.running) {
                            Text(
                                text = "下载失败：${download.error}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.danger,
                                modifier = Modifier.padding(top = 2.dp, end = ComicsSpacing.xs),
                            )
                        }
                    }
                }
            }
            Text(
                text = "切换章节需要联网；已下载的章节可离线阅读。",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                modifier = Modifier.padding(horizontal = ComicsSpacing.lg, vertical = ComicsSpacing.sm),
            )
        }
    }
}

@Composable
private fun SmallActionPill(
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = palette.onAccentSoft,
        maxLines = 1,
        modifier = Modifier
            .padding(horizontal = ComicsSpacing.xxs)
            .clip(ComicsShapes.Pill)
            .background(palette.accentSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun ReaderError(
    message: String,
    background: Color,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            ComicsIcon(
                kind = ComicsIconKind.Archive,
                contentDescription = null,
                tint = Color.White,
                size = 34.dp,
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "无法打开这本漫画",
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.72f),
        )
        Spacer(modifier = Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ReaderDialogButton(label = "重试", onClick = onRetry, primary = true)
            ReaderDialogButton(label = "返回书架", onClick = onBack, primary = false)
        }
    }
}

@Composable
private fun ReaderDialogButton(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
) {
    val palette = LocalComicsPalette.current
    val bg = if (primary) palette.accent else Color.White.copy(alpha = 0.16f)
    val fg = if (primary) palette.onAccent else Color.White
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        modifier = Modifier
            .clip(ComicsShapes.Pill)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

/** 阅读设置底部面板：分组卡片承载选项、开关、背景色与亮度，样式与图源 / 书架页统一。 */
@Composable
private fun BoxScope.ReaderSettingsSheet(
    visible: Boolean,
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    var brightnessDraft by remember(visible) { mutableStateOf(settings.brightness) }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(ComicsMotion.FAST)),
        exit = fadeOut(tween(ComicsMotion.MEDIUM)),
        modifier = Modifier.matchParentSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
    }
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(tween(ComicsMotion.MEDIUM, easing = ComicsMotion.Easing)) { it },
        exit = slideOutVertically(tween(ComicsMotion.MEDIUM, easing = ComicsMotion.Easing)) { it },
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(palette.surface)
                .navigationBarsPadding()
                .padding(horizontal = ComicsSpacing.lg),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = ComicsSpacing.xs)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(ComicsShapes.Pill)
                    .background(palette.surfaceAlt),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = ComicsSpacing.xs, bottom = ComicsSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "阅读设置",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.text,
                    modifier = Modifier.weight(1f),
                )
                CircleIconButton(
                    icon = ComicsIconKind.Close,
                    label = "关闭阅读设置",
                    onClick = onDismiss,
                    size = 38.dp,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = ComicsSpacing.sm),
            ) {
                Spacer(modifier = Modifier.height(ComicsSpacing.xs))
                GroupLabel("阅读模式")
                SectionCard {
                    ReadingMode.entries.forEach { mode ->
                        OptionRow(
                            label = mode.label,
                            selected = mode == settings.readingMode,
                            onClick = { onUpdate { it.copy(readingMode = mode) } },
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
                if (settings.readingMode == ReadingMode.SINGLE) {
                    Spacer(modifier = Modifier.height(ComicsSpacing.md))
                    SectionCard {
                        ToggleRow(
                            title = "横屏自动双页",
                            subtitle = "横屏时单页模式按双页拼合显示，宽图仍单独占一屏；关闭后横屏也保持单页",
                            checked = settings.landscapeDoublePage,
                            onCheckedChange = { enable -> onUpdate { it.copy(landscapeDoublePage = enable) } },
                        )
                    }
                }
                if (settings.readingMode != ReadingMode.SCROLL) {
                    Spacer(modifier = Modifier.height(ComicsSpacing.md))
                    GroupLabel("翻页方向")
                    SectionCard {
                        ReadingDirection.entries.forEach { direction ->
                            OptionRow(
                                label = direction.label,
                                selected = direction == settings.direction,
                                onClick = { onUpdate { it.copy(direction = direction) } },
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "日漫 / 港漫通常选择从右到左。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        modifier = Modifier.padding(start = ComicsSpacing.xxs, top = ComicsSpacing.xs),
                    )
                    if (settings.readingMode == ReadingMode.DOUBLE) {
                        Spacer(modifier = Modifier.height(ComicsSpacing.md))
                        SectionCard {
                            ToggleRow(
                                title = "封面单独显示",
                                subtitle = "双页拼合时第一页单独占一屏，从第二页起两两配对",
                                checked = settings.doublePageCover,
                                onCheckedChange = { alone -> onUpdate { it.copy(doublePageCover = alone) } },
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(ComicsSpacing.md))
                    SectionCard {
                        ToggleRow(
                            title = "页间间隙",
                            subtitle = "关闭后页面上下无缝衔接",
                            checked = settings.webtoonGap,
                            onCheckedChange = { gap -> onUpdate { it.copy(webtoonGap = gap) } },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(ComicsSpacing.md))
                GroupLabel("背景颜色")
                SectionCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = ComicsSpacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(ComicsSpacing.md),
                    ) {
                        ReaderBackground.entries.forEach { bg ->
                            val selected = bg == settings.background
                            Column(
                                modifier = Modifier
                                    .clip(ComicsShapes.Chip)
                                    .clickable { onUpdate { it.copy(background = bg) } }
                                    .padding(ComicsSpacing.xxs),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) palette.accent else palette.surfaceAlt),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(bg.argb))
                                            .border(1.dp, palette.hairline, CircleShape),
                                    )
                                }
                                Spacer(modifier = Modifier.height(ComicsSpacing.xxs))
                                Text(
                                    text = bg.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) palette.onAccentSoft else palette.muted,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(ComicsSpacing.md))
                GroupLabel("亮度")
                SectionCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = ComicsSpacing.sm),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "画面亮度",
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.text,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${(brightnessDraft * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.accent,
                            )
                        }
                        ComicsSlider(
                            value = brightnessDraft,
                            onValueChange = { value -> brightnessDraft = ReaderSettings.clampBrightness(value) },
                            onValueChangeFinished = {
                                val value = brightnessDraft
                                onUpdate { it.copy(brightness = value) }
                            },
                            valueRange = ReaderSettings.MIN_BRIGHTNESS..1f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "调低亮度会压暗画面，适合夜间阅读（不修改系统亮度）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(ComicsSpacing.md))
                GroupLabel("页面旋转")
                SectionCard {
                    PageRotation.entries.forEach { rotation ->
                        OptionRow(
                            label = rotation.label,
                            selected = rotation == settings.pageRotation,
                            onClick = { onUpdate { it.copy(pageRotation = rotation) } },
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = "对所有页面生效；横版扫图或装订方向不对时使用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    modifier = Modifier.padding(start = ComicsSpacing.xxs, top = ComicsSpacing.xs),
                )
                Spacer(modifier = Modifier.height(ComicsSpacing.md))
                GroupLabel("阅读辅助")
                SectionCard {
                    ToggleRow(
                        title = "屏幕常亮",
                        subtitle = "阅读时保持屏幕点亮",
                        checked = settings.keepScreenOn,
                        onCheckedChange = { keep -> onUpdate { it.copy(keepScreenOn = keep) } },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(palette.hairline),
                    )
                    ToggleRow(
                        title = "音量键翻页",
                        subtitle = "音量下 = 下一页，音量上 = 上一页",
                        checked = settings.volumeKeys,
                        onCheckedChange = { keys -> onUpdate { it.copy(volumeKeys = keys) } },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(palette.hairline),
                    )
                    ToggleRow(
                        title = "裁去白边",
                        subtitle = "自动裁掉页面四周的纯色留白（白边 / 黑边），只对四角同色的页面生效",
                        checked = settings.cropMargins,
                        onCheckedChange = { crop -> onUpdate { it.copy(cropMargins = crop) } },
                    )
                }
                Spacer(modifier = Modifier.height(ComicsSpacing.md))
            }
            PillActionButton(
                label = "完成",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = ComicsSpacing.sm),
                onClick = onDismiss,
            )
        }
    }
}

@Composable
private fun BookmarksDialog(
    bookmarks: List<Bookmark>,
    onJump: (Int) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        shape = ComicsShapes.Hero,
        title = { Text(text = "书签", color = palette.text) },
        text = {
            if (bookmarks.isEmpty()) {
                Text(
                    text = "还没有书签。阅读时点右上角的书签图标，即可为当前页添加书签。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    bookmarks.forEach { bookmark ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ComicsShapes.Chip)
                                .background(palette.surfaceAlt)
                                .clickable { onJump(bookmark.pageIndex) }
                                .padding(start = ComicsSpacing.sm, end = ComicsSpacing.xxs, top = ComicsSpacing.xxs, bottom = ComicsSpacing.xxs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "第 ${bookmark.pageIndex + 1} 页",
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.text,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable { onDelete(bookmark.id) },
                                contentAlignment = Alignment.Center,
                            ) {
                                ComicsIcon(
                                    kind = ComicsIconKind.Trash,
                                    contentDescription = "删除第 ${bookmark.pageIndex + 1} 页书签",
                                    tint = palette.danger,
                                    size = 18.dp,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "关闭", color = palette.accent)
            }
        },
    )
}
