package com.zenkit.comics.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zenkit.comics.domain.Bookmark
import com.zenkit.comics.domain.PageProgress
import com.zenkit.comics.domain.ReaderBackground
import com.zenkit.comics.domain.ReaderSettings
import com.zenkit.comics.domain.ReadingDirection
import com.zenkit.comics.domain.ReadingMode
import com.zenkit.comics.domain.SpreadLayout
import com.zenkit.comics.ui.components.ComicsIcon
import com.zenkit.comics.ui.components.ComicsIconKind
import com.zenkit.comics.ui.components.WebtoonPage
import com.zenkit.comics.ui.components.ZoomablePage
import com.zenkit.comics.ui.theme.ComicsShapes
import com.zenkit.comics.ui.theme.LocalComicsPalette
import kotlinx.coroutines.launch

@Composable
fun ReaderScreen(
    viewModel: ComicsViewModel,
    state: ReaderUiState,
    settings: ReaderSettings,
    onBack: () -> Unit,
) {
    val background = Color(settings.background.argb)
    var chromeVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var jumpPage by remember { mutableStateOf<Int?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(view, settings.keepScreenOn, state.book) {
        view.keepScreenOn = settings.keepScreenOn && state.book != null
        onDispose { view.keepScreenOn = false }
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

            state.loading || state.book == null -> CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.Center),
            )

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
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (chromeVisible) {
                    ReaderTopBar(
                        state = state,
                        settings = settings,
                        onBack = onBack,
                        onToggleBookmark = { viewModel.toggleBookmark(state.currentPage) },
                        onOpenSettings = { showSettings = true },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    ReaderBottomBar(
                        state = state,
                        settings = settings,
                        onOpenBookmarks = { showBookmarks = true },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }

    if (showSettings) {
        ReaderSettingsDialog(
            settings = settings,
            onUpdate = { transform -> viewModel.updateReaderSettings(transform) },
            onDismiss = { showSettings = false },
        )
    }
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

        LaunchedEffect(pagerState, spreads, settings.direction) {
            snapshotFlow { pagerState.currentPage }.collect { index ->
                val spread = spreads.getOrNull(index) ?: return@collect
                viewModel.onPageChanged(spread.pages.min())
                val order = SpreadLayout.displayOrder(spread, settings.direction)
                val reqW = if (order.size <= 1) screenWidthPx else screenWidthPx / 2
                val neighbors = listOfNotNull(spreads.getOrNull(index + 1), spreads.getOrNull(index - 1))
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
                horizontalArrangement = Arrangement.Center,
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
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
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
    modifier: Modifier = Modifier,
) {
    val pages = state.pages
    if (pages.isEmpty()) return
    val background = Color(settings.background.argb)
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceAtLeast(1)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = state.currentPage.coerceIn(0, pages.lastIndex),
    )

    LaunchedEffect(listState, pages) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
            val page = index.coerceIn(0, pages.lastIndex)
            viewModel.onPageChanged(page)
            val preload = listOf(page + 1, page + 2, page - 1).filter { it in pages.indices && it != page }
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
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalComicsPalette.current
    val book = state.book ?: return
    val bookmarked = state.bookmarks.any { it.pageIndex == state.currentPage }
    val subtitle = buildString {
        val author = book.author?.takeIf { it.isNotBlank() }
        if (author != null) {
            append(author)
            append(" · ")
        }
        append(book.format.label)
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
            .background(palette.scrim)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BarCircleButton(
                icon = ComicsIconKind.Back,
                label = "返回书架",
                onClick = onBack,
            )
            Spacer(modifier = Modifier.width(10.dp))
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
            Spacer(modifier = Modifier.width(8.dp))
            BarCircleButton(
                icon = if (bookmarked) ComicsIconKind.BookmarkFilled else ComicsIconKind.Bookmark,
                label = if (bookmarked) "取消当前页书签" else "为当前页添加书签",
                onClick = onToggleBookmark,
                tint = if (bookmarked) palette.accent else Color.White,
            )
            Spacer(modifier = Modifier.width(8.dp))
            BarCircleButton(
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
    onOpenBookmarks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalComicsPalette.current
    val pageCount = state.pages.size.coerceAtLeast(1)
    val progress = PageProgress.percent(state.currentPage, pageCount)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.scrim)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(ComicsShapes.Pill),
            color = palette.accent,
            trackColor = Color.White.copy(alpha = 0.18f),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = pageLabel(state, settings),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Row(
                modifier = Modifier
                    .clip(ComicsShapes.Pill)
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable(onClick = onOpenBookmarks)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ComicsIcon(
                    kind = ComicsIconKind.Bookmark,
                    contentDescription = null,
                    tint = Color.White,
                    size = 15.dp,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "书签 ${state.bookmarks.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }
    }
}

private fun pageLabel(state: ReaderUiState, settings: ReaderSettings): String {
    val total = state.pages.size
    if (total == 0) return ""
    return if (settings.readingMode == ReadingMode.SCROLL) {
        val current = state.currentPage.coerceIn(0, total - 1)
        "第 ${current + 1} / $total 页 · ${PageProgress.percentText(PageProgress.percent(current, total))}"
    } else {
        val spread = state.spreads.getOrNull(SpreadLayout.spreadIndexOfPage(state.spreads, state.currentPage))
        if (spread != null && spread.pages.size > 1) {
            val first = spread.pages.min() + 1
            val last = spread.pages.max() + 1
            val percent = PageProgress.percentText(PageProgress.percent(state.currentPage, total))
            "第 $first–$last / $total 页 · $percent"
        } else {
            val current = state.currentPage.coerceIn(0, total - 1)
            "第 ${current + 1} / $total 页 · ${PageProgress.percentText(PageProgress.percent(current, total))}"
        }
    }
}

@Composable
private fun BarCircleButton(
    icon: ComicsIconKind,
    label: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        ComicsIcon(kind = icon, contentDescription = label, tint = tint, size = 19.dp)
    }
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
        Spacer(modifier = Modifier.height(20.dp))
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
    val shape = ComicsShapes.Pill
    val bg = if (primary) palette.accent else Color.White.copy(alpha = 0.16f)
    val fg = if (primary) palette.onAccent else Color.White
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

@Composable
private fun ReaderSettingsDialog(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text(text = "阅读设置", color = palette.text) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                SectionLabel("阅读模式")
                OptionChipRow(
                    options = ReadingMode.entries,
                    selected = settings.readingMode,
                    label = { it.label },
                    onSelect = { mode -> onUpdate { it.copy(readingMode = mode) } },
                )
                if (settings.readingMode != ReadingMode.SCROLL) {
                    SectionLabel("翻页方向")
                    OptionChipRow(
                        options = ReadingDirection.entries,
                        selected = settings.direction,
                        label = { it.label },
                        onSelect = { direction -> onUpdate { it.copy(direction = direction) } },
                    )
                    Text(
                        text = "日漫 / 港漫通常选择从右到左。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                    )
                } else {
                    Spacer(modifier = Modifier.height(14.dp))
                    SwitchRow(
                        title = "页间间隙",
                        subtitle = "关闭后页面上下无缝衔接",
                        checked = settings.webtoonGap,
                        onCheckedChange = { gap -> onUpdate { it.copy(webtoonGap = gap) } },
                    )
                }
                SectionLabel("背景颜色")
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ReaderBackground.entries.forEach { bg ->
                        val selected = bg == settings.background
                        Column(
                            modifier = Modifier.clickable { onUpdate { it.copy(background = bg) } },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(bg.argb))
                                    .then(
                                        if (selected) {
                                            Modifier.background(palette.accent, CircleShape).padding(3.dp)
                                        } else {
                                            Modifier.padding(3.dp)
                                        },
                                    )
                                    .clip(CircleShape)
                                    .background(Color(bg.argb)),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = bg.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) palette.onAccentSoft else palette.muted,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                SwitchRow(
                    title = "屏幕常亮",
                    subtitle = "阅读时保持屏幕点亮",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { keep -> onUpdate { it.copy(keepScreenOn = keep) } },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "完成", color = palette.accent)
            }
        },
    )
}

@Composable
private fun SectionLabel(text: String) {
    val palette = LocalComicsPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = palette.muted,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun <T> OptionChipRow(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    val palette = LocalComicsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            val isSelected = option == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ComicsShapes.Chip)
                    .background(if (isSelected) palette.accentSoft else palette.surfaceAlt)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label(option),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (isSelected) palette.onAccentSoft else palette.text,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                )
                if (isSelected) {
                    ComicsIcon(
                        kind = ComicsIconKind.Check,
                        contentDescription = "已选中",
                        tint = palette.onAccentSoft,
                        size = 18.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalComicsPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.text,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.muted,
                uncheckedTrackColor = palette.surfaceAlt,
                uncheckedBorderColor = palette.hairline,
            ),
        )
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
                ) {
                    bookmarks.forEach { bookmark ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ComicsShapes.Chip)
                                .clickable { onJump(bookmark.pageIndex) }
                                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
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
