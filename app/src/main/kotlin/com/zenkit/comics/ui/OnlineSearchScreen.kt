package com.zenkit.comics.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zenkit.comics.domain.source.SourceChapter
import com.zenkit.comics.domain.source.SourceSearchItem
import com.zenkit.comics.ui.components.ComicsIcon
import com.zenkit.comics.ui.components.ComicsIconKind
import com.zenkit.comics.ui.theme.ComicsShapes
import com.zenkit.comics.ui.theme.LocalComicsPalette

@Composable
fun OnlineSearchScreen(
    viewModel: ComicsViewModel,
    state: OnlineSearchUiState,
    downloads: Map<String, ChapterDownloadState>,
    onBack: () -> Unit,
) {
    val detail = state.detail
    if (detail != null) {
        OnlineDetailView(
            viewModel = viewModel,
            state = state,
            detail = detail,
            downloads = downloads,
            onBack = { viewModel.closeOnlineDetail() },
        )
    } else {
        BackHandler(onBack = onBack)
        OnlineSearchView(
            viewModel = viewModel,
            state = state,
            onBack = onBack,
        )
    }
}

@Composable
private fun SearchBackButton(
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
        ComicsIcon(kind = ComicsIconKind.Back, contentDescription = label, tint = palette.text, size = 20.dp)
    }
}

@Composable
private fun PillButton(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    val bg = when {
        !enabled -> palette.surfaceAlt
        primary -> palette.accent
        else -> palette.surface
    }
    val fg = when {
        !enabled -> palette.muted
        primary -> palette.onAccent
        else -> palette.text
    }
    Box(
        modifier = modifier
            .clip(ComicsShapes.Pill)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun RemoteCoverImage(
    viewModel: ComicsViewModel,
    sourceId: String,
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalComicsPalette.current
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = sourceId, key2 = url) {
        value = viewModel.remoteCoverBitmap(sourceId, url, 240, 320)
    }
    Box(modifier.background(palette.surfaceAlt), contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            ComicsIcon(
                kind = ComicsIconKind.Source,
                contentDescription = null,
                tint = palette.muted.copy(alpha = 0.5f),
                size = 26.dp,
            )
        }
    }
}

@Composable
private fun OnlineSearchView(
    viewModel: ComicsViewModel,
    state: OnlineSearchUiState,
    onBack: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchBackButton(label = "返回图源", onClick = onBack)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "在线搜索",
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text,
                )
                Text(
                    text = "图源：${state.sourceName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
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
                    if (state.query.isEmpty()) {
                        Text(
                            text = "输入漫画名或作者",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                        )
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = { viewModel.setOnlineQuery(it) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.text),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            PillButton(
                label = if (state.searching) "搜索中…" else "搜索",
                primary = true,
                enabled = !state.searching,
                onClick = { viewModel.submitOnlineSearch() },
            )
        }

        Text(
            text = "搜索与加载封面、图片会联网访问该图源；请只搜索你有权访问的内容，并遵守当地法律与站点条款。",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
        )

        when {
            state.searching -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = palette.accent)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "正在向图源请求搜索结果…",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                    )
                }
            }
            state.error != null -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.text,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    PillButton(label = "重试", primary = true, onClick = { viewModel.submitOnlineSearch() })
                }
            }
            state.results.isEmpty() && !state.searched -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "输入关键词后点「搜索」，结果会显示在这里。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                )
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.results, key = { it.url }) { item ->
                    SearchResultRow(
                        viewModel = viewModel,
                        sourceId = state.sourceId,
                        item = item,
                        onClick = { viewModel.openOnlineDetail(item) },
                    )
                }
                item(key = "footer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            state.loadingMore -> Text(
                                text = "正在加载更多…",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted,
                            )
                            state.canLoadMore -> PillButton(
                                label = "加载更多",
                                primary = false,
                                onClick = { viewModel.loadMoreOnlineSearch() },
                            )
                            state.results.isNotEmpty() -> Text(
                                text = "没有更多了",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    viewModel: ComicsViewModel,
    sourceId: String,
    item: SourceSearchItem,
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
        RemoteCoverImage(
            viewModel = viewModel,
            sourceId = sourceId,
            url = item.coverUrl,
            contentDescription = null,
            modifier = Modifier
                .width(54.dp)
                .aspectRatio(0.72f)
                .clip(ComicsShapes.Cover),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                color = palette.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val author = item.author?.takeIf { it.isNotBlank() }
            if (author != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = author,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "点击查看详情与章节",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun OnlineDetailView(
    viewModel: ComicsViewModel,
    state: OnlineSearchUiState,
    detail: OnlineDetailUiState,
    downloads: Map<String, ChapterDownloadState>,
    onBack: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    BackHandler(onBack = onBack)
    val comic = detail.detail
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchBackButton(label = "返回搜索结果", onClick = onBack)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = comic?.title?.takeIf { it.isNotBlank() } ?: detail.item.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "图源：${state.sourceName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        when {
            detail.loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = palette.accent)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "正在加载详情与章节列表…",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                    )
                }
            }
            detail.error != null || comic == null -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = detail.error ?: "详情加载失败",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.text,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    PillButton(
                        label = "重试",
                        primary = true,
                        onClick = { viewModel.openOnlineDetail(detail.item) },
                    )
                }
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ComicsShapes.Panel)
                            .background(palette.surface)
                            .padding(14.dp),
                    ) {
                        Row {
                            RemoteCoverImage(
                                viewModel = viewModel,
                                sourceId = state.sourceId,
                                url = comic.coverUrl ?: detail.item.coverUrl,
                                contentDescription = "《${comic.title}》封面",
                                modifier = Modifier
                                    .width(92.dp)
                                    .aspectRatio(0.72f)
                                    .clip(ComicsShapes.Cover),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = comic.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.text,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val author = (comic.author ?: detail.item.author)?.takeIf { it.isNotBlank() }
                                if (author != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "作者：$author",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.muted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (comic.tags.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = comic.tags.joinToString(" / "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.muted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "共 ${comic.chapters.size} 章" +
                                        if (detail.onShelf) " · 已在书架" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (detail.onShelf) palette.accent else palette.muted,
                                )
                            }
                        }
                        if (!comic.description.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = comic.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(
                                label = if (detail.onShelf) "已在书架" else "加入书架",
                                primary = false,
                                enabled = !detail.onShelf,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.addToShelfFromDetail() },
                            )
                            PillButton(
                                label = "开始阅读",
                                primary = true,
                                enabled = comic.chapters.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                                onClick = { comic.chapters.firstOrNull()?.let { viewModel.openOnlineChapter(it.url) } },
                            )
                        }
                    }
                }

                val offlineCount = comic.chapters.count { it.url in detail.offlineChapters }
                item(key = "chapters-title") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "章节 · 共 ${comic.chapters.size} 章",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.text,
                            modifier = Modifier.weight(1f),
                        )
                        if (offlineCount > 0) {
                            Text(
                                text = "已离线 $offlineCount 章",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accent,
                            )
                        }
                    }
                }

                if (comic.chapters.isEmpty()) {
                    item(key = "no-chapters") {
                        Text(
                            text = "没有解析到章节列表。请检查图源规则的章节正则，或换一个图源再试。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                        )
                    }
                } else {
                    items(comic.chapters, key = { it.url }) { chapter ->
                        DetailChapterRow(
                            chapter = chapter,
                            download = downloads[chapter.url],
                            offline = chapter.url in detail.offlineChapters,
                            onOpen = { viewModel.openOnlineChapter(chapter.url) },
                            onDownload = { viewModel.downloadChapterFromDetail(chapter.url) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailChapterRow(
    chapter: SourceChapter,
    download: ChapterDownloadState?,
    offline: Boolean,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ComicsShapes.Control)
            .background(palette.surface)
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val group = chapter.group?.takeIf { it.isNotBlank() }
                if (group != null) {
                    Text(
                        text = group,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when {
                download?.running == true -> Text(
                    text = if (download.total > 0) "${download.done}/${download.total}" else "准备中",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                offline -> Row(verticalAlignment = Alignment.CenterVertically) {
                    ComicsIcon(
                        kind = ComicsIconKind.Check,
                        contentDescription = null,
                        tint = palette.accent,
                        size = 14.dp,
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "已离线",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                    )
                }
                else -> TextButton(onClick = onDownload) {
                    Text(
                        text = if (download?.error != null) "重试" else "下载",
                        color = palette.accent,
                    )
                }
            }
        }
        if (download?.error != null && !download.running) {
            Text(
                text = "下载失败：${download.error}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.danger,
                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
            )
        }
    }
}
