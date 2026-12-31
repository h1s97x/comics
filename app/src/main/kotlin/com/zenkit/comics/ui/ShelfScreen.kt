package com.zenkit.comics.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zenkit.comics.domain.AppSettings
import com.zenkit.comics.domain.PageProgress
import com.zenkit.comics.domain.ShelfComic
import com.zenkit.comics.domain.ShelfSort
import com.zenkit.comics.domain.ShelfSorter
import com.zenkit.comics.domain.ThemeMode
import com.zenkit.comics.ui.components.ComicCoverImage
import com.zenkit.comics.ui.components.ComicsIcon
import com.zenkit.comics.ui.components.ComicsIconKind
import com.zenkit.comics.ui.theme.ComicsShapes
import com.zenkit.comics.ui.theme.LocalComicsPalette

@Composable
fun ShelfScreen(
    viewModel: ComicsViewModel,
    state: ShelfUiState,
    settings: AppSettings,
    onImportFolder: () -> Unit,
    onImportArchive: () -> Unit,
    onOpenSources: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    var sortMenu by remember { mutableStateOf(false) }
    var themeDialog by remember { mutableStateOf(false) }
    val continueReading = remember(state.comics) { ShelfSorter.recentlyRead(state.comics) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                CircleActionButton(
                    icon = ComicsIconKind.Source,
                    label = "在线图源",
                    onClick = onOpenSources,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box {
                    CircleActionButton(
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
                Spacer(modifier = Modifier.width(8.dp))
                CircleActionButton(
                    icon = ComicsIconKind.Settings,
                    label = "外观",
                    onClick = { themeDialog = true },
                )
            }

            if (state.totalCount > 0) {
                SearchField(
                    query = state.query,
                    onQueryChange = { viewModel.setSearchQuery(it) },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }

            if (!state.loaded) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = palette.accent)
                }
            } else if (state.totalCount == 0) {
                EmptyShelf(
                    modifier = Modifier.weight(1f),
                    onImportFolder = onImportFolder,
                    onImportArchive = onImportArchive,
                    onOpenSources = onOpenSources,
                )
            } else if (state.comics.isEmpty()) {
                NoMatches(modifier = Modifier.weight(1f))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 4.dp,
                        bottom = 24.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (continueReading != null && state.query.isBlank()) {
                        item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                            ContinueReadingCard(
                                viewModel = viewModel,
                                item = continueReading,
                                onClick = { viewModel.openReader(continueReading.comic.id) },
                            )
                        }
                    }
                    item(key = "import-bar", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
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
                    items(state.comics, key = { it.comic.id }) { item ->
                        ComicCard(
                            viewModel = viewModel,
                            item = item,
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
                        .clip(ComicsShapes.Panel)
                        .background(palette.surface)
                        .padding(horizontal = 28.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(
                        color = palette.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "正在导入…",
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.text,
                    )
                    Text(
                        text = "大目录与压缩包需要复制并扫描页面",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                    )
                }
            }
        }

        if (themeDialog) {
            ThemeDialog(
                current = settings.themeMode,
                onSelect = {
                    themeDialog = false
                    viewModel.setThemeMode(it)
                },
                onDismiss = { themeDialog = false },
            )
        }
    }
}

@Composable
private fun CircleActionButton(
    icon: ComicsIconKind,
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(palette.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        ComicsIcon(kind = icon, contentDescription = label, tint = palette.text, size = 20.dp)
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
            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center,
            ) {
                ComicsIcon(
                    kind = ComicsIconKind.Close,
                    contentDescription = "清除搜索",
                    tint = palette.muted,
                    size = 14.dp,
                )
            }
        }
    }
}

@Composable
private fun NoMatches(modifier: Modifier = Modifier) {
    val palette = LocalComicsPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "没有找到匹配的漫画",
            style = MaterialTheme.typography.titleMedium,
            color = palette.text,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "换个关键词试试，或清空搜索框显示全部。",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.muted,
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
    onClick: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ComicsShapes.Panel)
            .background(palette.surface)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ComicCoverImage(
            viewModel = viewModel,
            comic = item.comic,
            contentDescription = null,
            modifier = Modifier
                .width(56.dp)
                .aspectRatio(0.72f)
                .clip(ComicsShapes.Cover),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "继续阅读",
                style = MaterialTheme.typography.labelMedium,
                color = palette.onAccentSoft,
            )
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
                    .height(3.dp)
                    .clip(ComicsShapes.Pill),
                color = palette.accent,
                trackColor = palette.surfaceAlt,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ComicCard(
    viewModel: ComicsViewModel,
    item: ShelfComic,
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
                .clip(ComicsShapes.Cover),
        ) {
            ComicCoverImage(
                viewModel = viewModel,
                comic = comic,
                contentDescription = "《${comic.title}》封面",
                modifier = Modifier.fillMaxSize(),
            )
            if (comic.isOnline) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .clip(ComicsShapes.Pill)
                        .background(Color(0x99000000))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "在线",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
            }
            if (item.isStarted) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x66000000)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.percent)
                            .height(3.dp)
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
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = comic.title,
            style = MaterialTheme.typography.titleSmall,
            color = palette.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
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
    onImportFolder: () -> Unit,
    onImportArchive: () -> Unit,
    onOpenSources: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            ComicsIcon(
                kind = ComicsIconKind.Archive,
                contentDescription = null,
                tint = palette.accent,
                size = 34.dp,
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "书架还是空的",
            style = MaterialTheme.typography.titleLarge,
            color = palette.text,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "从系统文件选择器导入一本漫画文件夹，或选择 ZIP / CBZ / RAR / CBR / 7Z / CB7 / EPUB 压缩包。文件会复制到应用私有目录，离线即可阅读。",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.muted,
        )
        Spacer(modifier = Modifier.height(22.dp))
        ImportPill(
            icon = ComicsIconKind.Folder,
            label = "导入文件夹",
            modifier = Modifier.fillMaxWidth(),
            onClick = onImportFolder,
        )
        Spacer(modifier = Modifier.height(10.dp))
        ImportPill(
            icon = ComicsIconKind.Archive,
            label = "导入压缩包",
            modifier = Modifier.fillMaxWidth(),
            onClick = onImportArchive,
        )
        Spacer(modifier = Modifier.height(10.dp))
        ImportPill(
            icon = ComicsIconKind.Source,
            label = "管理在线图源",
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenSources,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "也可以导入自己有权访问的在线图源 JSON 规则，应用不内置任何图源。EPUB 仅支持图片型；带密码的压缩包暂不支持",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
        )
    }
}

@Composable
private fun ThemeDialog(
    current: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text(text = "外观", color = palette.text) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ComicsShapes.Control)
                            .clickable { onSelect(mode) }
                            .padding(horizontal = 8.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.text,
                            modifier = Modifier.weight(1f),
                        )
                        if (mode == current) {
                            ComicsIcon(
                                kind = ComicsIconKind.Check,
                                contentDescription = "已选中",
                                tint = palette.accent,
                                size = 20.dp,
                            )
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
