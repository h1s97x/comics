package com.zenkit.comics.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zenkit.comics.domain.AppSettings
import com.zenkit.comics.domain.LayoutPolicy
import com.zenkit.comics.domain.PageProgress
import com.zenkit.comics.domain.ShelfComic
import com.zenkit.comics.domain.ShelfFilter
import com.zenkit.comics.domain.ShelfSort
import com.zenkit.comics.domain.ShelfSorter
import com.zenkit.comics.domain.ThemeMode
import com.zenkit.comics.ui.components.CircleIconButton
import com.zenkit.comics.ui.components.ComicCoverImage
import com.zenkit.comics.ui.components.ComicsIcon
import com.zenkit.comics.ui.components.ComicsIconKind
import com.zenkit.comics.ui.components.IconBadge
import com.zenkit.comics.ui.components.OptionRow
import com.zenkit.comics.ui.components.PillActionButton
import com.zenkit.comics.ui.components.SkeletonBlock
import com.zenkit.comics.ui.components.StatusPill
import com.zenkit.comics.ui.theme.ComicsShapes
import com.zenkit.comics.ui.theme.ComicsSpacing
import com.zenkit.comics.ui.theme.LocalComicsPalette

@Composable
fun ShelfScreen(
    viewModel: ComicsViewModel,
    state: ShelfUiState,
    settings: AppSettings,
    onImportFolder: () -> Unit,
    onImportArchive: () -> Unit,
    onOpenSources: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    var sortMenu by remember { mutableStateOf(false) }
    var themeDialog by remember { mutableStateOf(false) }
    val continueReading = remember(state.comics) { ShelfSorter.recentlyRead(state.comics) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        val shelfColumns = LayoutPolicy.shelfColumns(maxWidth.value)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = ComicsSpacing.lg, end = ComicsSpacing.md, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "我的书架",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                    )
                    Text(
                        text = "漫画",
                        style = MaterialTheme.typography.headlineLarge,
                        color = palette.text,
                    )
                    Text(
                        text = when {
                            state.totalCount == 0 -> "本地漫画阅读器 · 可添加在线图源"
                            state.query.isNotBlank() -> "书架 · ${state.comics.size} / ${state.totalCount} 本"
                            state.onlineCount > 0 && state.onlineCount == state.totalCount -> "书架 · ${state.totalCount} 本 · 全部在线"
                            state.onlineCount > 0 -> "书架 · ${state.totalCount} 本 · 在线 ${state.onlineCount} · 本地 ${state.totalCount - state.onlineCount}"
                            else -> "书架 · ${state.totalCount} 本 · 全部本地存储"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                    )
                }
                CircleIconButton(
                    icon = ComicsIconKind.Source,
                    label = "在线图源",
                    onClick = onOpenSources,
                )
                Spacer(modifier = Modifier.width(ComicsSpacing.xs))
                Box {
                    CircleIconButton(
                        icon = ComicsIconKind.Sort,
                        label = "排序",
                        onClick = { sortMenu = true },
                    )
                    DropdownMenu(
                        expanded = sortMenu,
                        onDismissRequest = { sortMenu = false },
                        containerColor = palette.surface,
                    ) {
                        ShelfSort.entries.forEach { sort ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = sort.label,
                                        color = palette.text,
                                        fontWeight = if (sort == settings.shelfSort) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                },
                                trailingIcon = {
                                    if (sort == settings.shelfSort) {
                                        ComicsIcon(
                                            kind = ComicsIconKind.Check,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            size = 18.dp,
                                        )
                                    }
                                },
                                onClick = {
                                    sortMenu = false
                                    viewModel.setShelfSort(sort)
                                },
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(ComicsSpacing.xs))
                CircleIconButton(
                    icon = ComicsIconKind.Settings,
                    label = "设置",
                    onClick = { themeDialog = true },
                )
            }

            if (state.totalCount > 0) {
                SearchField(
                    query = state.query,
                    onQueryChange = { viewModel.setSearchQuery(it) },
                    modifier = Modifier.padding(horizontal = ComicsSpacing.lg, vertical = 6.dp),
                )
                FilterRow(
                    state = state,
                    onSelect = { viewModel.setShelfFilter(it) },
                    modifier = Modifier.padding(start = ComicsSpacing.lg, end = ComicsSpacing.lg, bottom = 4.dp),
                )
            }

            if (!state.loaded) {
                ShelfSkeleton(modifier = Modifier.weight(1f))
            } else if (state.totalCount == 0) {
                EmptyShelf(
                    modifier = Modifier.weight(1f),
                    sourceCount = state.sourceCount,
                    onImportFolder = onImportFolder,
                    onImportArchive = onImportArchive,
                    onOpenSources = onOpenSources,
                )
            } else if (state.comics.isEmpty()) {
                NoMatches(
                    query = state.query,
                    filter = state.filter,
                    onClear = { viewModel.clearShelfFilters() },
                    modifier = Modifier.weight(1f),
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(shelfColumns),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = ComicsSpacing.lg,
                        end = ComicsSpacing.lg,
                        top = 4.dp,
                        bottom = 28.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (continueReading != null && state.query.isBlank() && state.filter == ShelfFilter.ALL) {
                        item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                            ContinueReadingCard(
                                viewModel = viewModel,
                                item = continueReading,
                                coverVersion = state.coverVersion,
                                onClick = { viewModel.openReader(continueReading.comic.id) },
                            )
                        }
                    }
                    item(key = "import-bar", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ImportPill(
                                icon = ComicsIconKind.Folder,
                                label = "导入文件夹",
                                modifier = Modifier.weight(1f),
                                onClick = onImportFolder,
                            )
                            ImportPill(
                                icon = ComicsIconKind.Archive,
                                label = "导入压缩包",
                                modifier = Modifier.weight(1f),
                                onClick = onImportArchive,
                            )
                        }
                    }
                    item(key = "section", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = when {
                                    state.query.isNotBlank() -> "搜索结果"
                                    state.filter != ShelfFilter.ALL -> state.filter.label
                                    else -> "全部漫画"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.text,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${state.comics.size} 本",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted,
                            )
                        }
                    }
                    items(state.comics, key = { it.comic.id }) { item ->
                        ComicCard(
                            viewModel = viewModel,
                            item = item,
                            coverVersion = state.coverVersion,
                            onOpen = { viewModel.openReader(item.comic.id) },
                        )
                    }
                }
            }
        }

        if (state.importing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.scrim),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .clip(ComicsShapes.Hero)
                        .background(palette.surface)
                        .padding(horizontal = 32.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(
                        color = palette.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "正在导入…",
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.text,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "大目录与压缩包需要复制并扫描页面",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                    )
                }
            }
        }

        if (themeDialog) {
            SettingsDialog(
                current = settings.themeMode,
                sourceCount = state.sourceCount,
                onSelect = {
                    themeDialog = false
                    viewModel.setThemeMode(it)
                },
                onExportBackup = {
                    themeDialog = false
                    onExportBackup()
                },
                onImportBackup = {
                    themeDialog = false
                    onImportBackup()
                },
                onDismiss = { themeDialog = false },
            )
        }
    }
}

@Composable
private fun ShelfSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ComicsSpacing.lg, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SkeletonBlock(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp),
            shape = ComicsShapes.Panel,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SkeletonBlock(modifier = Modifier.weight(1f).height(44.dp))
            SkeletonBlock(modifier = Modifier.weight(1f).height(44.dp))
        }
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(2) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.72f),
                            shape = ComicsShapes.Cover,
                        )
                        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.8f).height(14.dp))
                        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.5f).height(11.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalComicsPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(ComicsShapes.Control)
            .background(palette.surface)
            .border(1.dp, palette.hairline, ComicsShapes.Control)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ComicsIcon(
            kind = ComicsIconKind.Search,
            contentDescription = null,
            tint = palette.muted,
            size = 18.dp,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "搜索标题或作者",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.text),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceAlt)
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center,
            ) {
                ComicsIcon(
                    kind = ComicsIconKind.Close,
                    contentDescription = "清除搜索",
                    tint = palette.muted,
                    size = 12.dp,
                )
            }
        }
    }
}

@Composable
private fun FilterRow(
    state: ShelfUiState,
    onSelect: (ShelfFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalComicsPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ShelfFilter.entries.forEach { filter ->
            val count = when (filter) {
                ShelfFilter.ALL -> state.totalCount
                ShelfFilter.LOCAL -> state.localCount
                ShelfFilter.ONLINE -> state.onlineCount
                ShelfFilter.STARTED -> state.startedCount
                ShelfFilter.UNREAD -> state.unreadCount
            }
            val selected = filter == state.filter
            Row(
                modifier = Modifier
                    .clip(ComicsShapes.Pill)
                    .background(if (selected) palette.accent else palette.surface)
                    .border(1.dp, if (selected) palette.accent else palette.hairline, ComicsShapes.Pill)
                    .clickable { onSelect(filter) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = filter.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) palette.onAccent else palette.text,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) palette.onAccent.copy(alpha = 0.82f) else palette.muted,
                )
            }
        }
    }
}

@Composable
private fun NoMatches(
    query: String,
    filter: ShelfFilter,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalComicsPalette.current
    val title = when {
        query.isNotBlank() && filter != ShelfFilter.ALL -> "没有符合的漫画"
        query.isNotBlank() -> "没有找到匹配的漫画"
        else -> "「${filter.label}」分组里还没有漫画"
    }
    val hint = when {
        query.isNotBlank() && filter != ShelfFilter.ALL -> "当前同时启用了搜索关键字和「${filter.label}」筛选，可清除后查看全部。"
        query.isNotBlank() -> "换个关键词试试，或清空搜索框显示全部。"
        else -> "换一个分组看看，或清除筛选显示全部漫画。"
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        IconBadge(icon = ComicsIconKind.Search, size = 64.dp, iconSize = 28.dp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.text,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.muted,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(18.dp))
        PillActionButton(
            label = "清除搜索和筛选",
            icon = ComicsIconKind.Close,
            primary = false,
            onClick = onClear,
        )
    }
}

@Composable
private fun ImportPill(
    icon: ComicsIconKind,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Row(
        modifier = modifier
            .clip(ComicsShapes.Control)
            .background(palette.surface)
            .border(1.dp, palette.hairline, ComicsShapes.Control)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        ComicsIcon(kind = icon, contentDescription = null, tint = palette.accent, size = 18.dp)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = palette.text,
            maxLines = 1,
        )
    }
}

@Composable
private fun ContinueReadingCard(
    viewModel: ComicsViewModel,
    item: ShelfComic,
    coverVersion: Int,
    onClick: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Column {
        Text(
            text = "继续阅读",
            style = MaterialTheme.typography.labelMedium,
            color = palette.muted,
            modifier = Modifier.padding(start = ComicsSpacing.xxs, bottom = ComicsSpacing.xs),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ComicsShapes.Panel)
                .background(palette.surface)
                .border(1.dp, palette.hairline, ComicsShapes.Panel)
                .clickable(onClick = onClick)
                .padding(ComicsSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ComicCoverImage(
                viewModel = viewModel,
                comic = item.comic,
                contentDescription = null,
                cacheVersion = coverVersion,
                modifier = Modifier
                    .width(62.dp)
                    .aspectRatio(0.72f)
                    .clip(ComicsShapes.Cover),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "上次读到",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.onAccentSoft,
                        modifier = Modifier
                            .clip(ComicsShapes.Pill)
                            .background(palette.accentSoft)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                    if (item.comic.isOnline) {
                        Spacer(modifier = Modifier.width(6.dp))
                        StatusPill(
                            text = "在线",
                            foreground = palette.onSuccessSoft,
                            background = palette.successSoft,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.comic.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = continueMeta(item),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { item.percent },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(ComicsShapes.Pill),
                    color = palette.accent,
                    trackColor = palette.surfaceAlt,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ComicCard(
    viewModel: ComicsViewModel,
    item: ShelfComic,
    coverVersion: Int,
    onOpen: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    val comic = item.comic
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .clip(ComicsShapes.Cover)
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menu = true },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(ComicsShapes.Cover)
                .border(1.dp, palette.hairline, ComicsShapes.Cover),
        ) {
            ComicCoverImage(
                viewModel = viewModel,
                comic = comic,
                contentDescription = "《${comic.title}》封面",
                cacheVersion = coverVersion,
                modifier = Modifier.fillMaxSize(),
            )
            StatusPill(
                text = if (comic.isOnline) "在线" else "本地",
                foreground = if (comic.isOnline) palette.onAccent else Color.White,
                background = if (comic.isOnline) palette.accent else Color(0xB3000000),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
            if (item.isStarted) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color(0x66000000)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.percent.coerceIn(0f, 1f))
                            .height(4.dp)
                            .background(palette.accent),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000))
                        .clickable { menu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    ComicsIcon(
                        kind = ComicsIconKind.More,
                        contentDescription = "更多操作",
                        tint = Color.White,
                        size = 18.dp,
                    )
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    containerColor = palette.surface,
                ) {
                    DropdownMenuItem(
                        text = { Text(text = "刷新封面", color = palette.text) },
                        leadingIcon = {
                            ComicsIcon(
                                kind = ComicsIconKind.Refresh,
                                contentDescription = null,
                                tint = palette.accent,
                                size = 18.dp,
                            )
                        },
                        onClick = {
                            menu = false
                            viewModel.refreshCover(comic)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = "删除漫画", color = palette.danger) },
                        leadingIcon = {
                            ComicsIcon(
                                kind = ComicsIconKind.Trash,
                                contentDescription = null,
                                tint = palette.danger,
                                size = 18.dp,
                            )
                        },
                        onClick = {
                            menu = false
                            confirmDelete = true
                        },
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = comic.title,
            style = MaterialTheme.typography.titleSmall,
            color = palette.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = shelfMeta(item),
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = palette.surface,
            title = { Text(text = "删除漫画", color = palette.text) },
            text = {
                Text(
                    text = if (comic.isOnline) {
                        "确定删除《${comic.title}》吗？该在线漫画的阅读进度、书签与已下载的离线章节会一并移除，且无法恢复。图源本身不受影响。"
                    } else {
                        "确定删除《${comic.title}》吗？已导入到应用内的漫画文件、阅读进度与书签会一并移除，且无法恢复。"
                    },
                    color = palette.muted,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.deleteComic(comic)
                    },
                ) {
                    Text(text = "删除", color = palette.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(text = "取消", color = palette.text)
                }
            },
        )
    }
}

private fun continueMeta(item: ShelfComic): String {
    val chapter = item.progress?.chapterTitle?.takeIf { it.isNotBlank() }
    if (item.comic.isOnline) {
        if (chapter != null) {
            return if (item.comic.pageCount > 0) {
                "$chapter · 本话共 ${item.comic.pageCount} 页"
            } else {
                chapter
            }
        }
        return "在线漫画 · 点击继续阅读"
    }
    return "第 ${item.currentPage + 1} / ${item.comic.pageCount} 页 · ${PageProgress.percentText(item.percent)}"
}

private fun shelfMeta(item: ShelfComic): String = buildString {
    val author = item.comic.author?.takeIf { it.isNotBlank() }
    if (author != null) {
        append(author)
        append(" · ")
    }
    if (item.comic.isOnline) {
        val chapter = item.progress?.chapterTitle?.takeIf { it.isNotBlank() }
        if (chapter != null) {
            append(chapter)
        } else {
            append("在线漫画")
        }
        if (item.comic.pageCount > 0) {
            append(" · 共 ${item.comic.pageCount} 页")
        }
    } else {
        append("共 ${item.comic.pageCount} 页")
        if (item.isStarted) {
            append(" · ")
            append(PageProgress.percentText(item.percent))
        }
    }
}

@Composable
private fun EmptyShelf(
    modifier: Modifier = Modifier,
    sourceCount: Int,
    onImportFolder: () -> Unit,
    onImportArchive: () -> Unit,
    onOpenSources: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    val guide = if (sourceCount > 0) {
        "已导入 $sourceCount 个在线图源。点右上角图源图标或下方「在线图源」即可搜索并加入书架；也可以导入本地漫画文件夹或压缩包。"
    } else {
        "还没有在线图源。先导入一本本地漫画（文件夹或 ZIP / CBZ / RAR / CBR / 7Z / CB7 / EPUB 压缩包）即可离线阅读；想看在线的，请到「在线图源」导入你自己有权访问的规则 JSON。"
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        IconBadge(icon = if (sourceCount > 0) ComicsIconKind.Source else ComicsIconKind.Archive)
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "书架还是空的",
            style = MaterialTheme.typography.titleLarge,
            color = palette.text,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = guide,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.muted,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        PillActionButton(
            label = "导入文件夹",
            icon = ComicsIconKind.Folder,
            modifier = Modifier.fillMaxWidth(),
            onClick = onImportFolder,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillActionButton(
                label = "导入压缩包",
                icon = ComicsIconKind.Archive,
                primary = false,
                modifier = Modifier.weight(1f),
                onClick = onImportArchive,
            )
            PillActionButton(
                label = if (sourceCount > 0) "去图源搜索" else "导入图源",
                icon = ComicsIconKind.Source,
                primary = false,
                modifier = Modifier.weight(1f),
                onClick = onOpenSources,
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "本地文件会复制到应用私有目录，离线即可阅读。应用不内置任何图源；EPUB 仅支持图片型；带密码的压缩包暂不支持。",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SettingsDialog(
    current: ThemeMode,
    sourceCount: Int,
    onSelect: (ThemeMode) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        shape = ComicsShapes.Hero,
        title = { Text(text = "设置", color = palette.text) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "外观",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent,
                )
                ThemeMode.entries.forEach { mode ->
                    OptionRow(
                        label = mode.label,
                        selected = mode == current,
                        onClick = { onSelect(mode) },
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "数据备份",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent,
                )
                Text(
                    text = "备份包含主题与阅读设置、$sourceCount 个图源、书架条目、阅读进度和书签，不含本地漫画文件与离线章节缓存。" +
                        "导入时会合并到现有数据并恢复设置，不会删除已有内容。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PillActionButton(
                        label = "导出备份",
                        icon = ComicsIconKind.Download,
                        modifier = Modifier.weight(1f),
                        onClick = onExportBackup,
                    )
                    PillActionButton(
                        label = "导入备份",
                        icon = ComicsIconKind.Archive,
                        primary = false,
                        modifier = Modifier.weight(1f),
                        onClick = onImportBackup,
                    )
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
