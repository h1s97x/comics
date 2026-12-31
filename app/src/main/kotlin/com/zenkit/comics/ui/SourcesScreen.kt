package com.zenkit.comics.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenkit.comics.domain.source.SourceDemo
import com.zenkit.comics.domain.source.SourceSummary
import com.zenkit.comics.ui.components.CircleIconButton
import com.zenkit.comics.ui.components.ComicsIcon
import com.zenkit.comics.ui.components.ComicsIconKind
import com.zenkit.comics.ui.components.ComicsSwitch
import com.zenkit.comics.ui.components.IconBadge
import com.zenkit.comics.ui.components.PillActionButton
import com.zenkit.comics.ui.components.SkeletonBlock
import com.zenkit.comics.ui.components.StatusPill
import com.zenkit.comics.ui.theme.ComicsShapes
import com.zenkit.comics.ui.theme.ComicsSpacing
import com.zenkit.comics.ui.theme.LocalComicsPalette

@Composable
fun SourcesScreen(
    viewModel: ComicsViewModel,
    state: SourcesUiState,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    var pendingDelete by remember { mutableStateOf<SourceSummary?>(null) }
    BackHandler(onBack = onBack)
    val enabledCount = state.sources.count { it.enabled }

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
                    .padding(start = ComicsSpacing.sm, end = ComicsSpacing.md, top = ComicsSpacing.sm, bottom = ComicsSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    icon = ComicsIconKind.Back,
                    label = "返回书架",
                    onClick = onBack,
                )
                Spacer(modifier = Modifier.width(ComicsSpacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "图源",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.text,
                    )
                    Text(
                        text = "在线图源管理 · 已导入 ${state.sources.size} 个 · 已启用 $enabledCount 个",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = ComicsSpacing.lg, end = ComicsSpacing.lg, top = ComicsSpacing.xs, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(ComicsSpacing.sm),
            ) {
                item(key = "notice") { NetworkNoticeCard() }
                item(key = "actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ComicsSpacing.xs),
                    ) {
                        SourceActionButton(
                            icon = ComicsIconKind.Folder,
                            label = "从文件导入",
                            modifier = Modifier.weight(1f),
                            onClick = onPickFile,
                        )
                        SourceActionButton(
                            icon = ComicsIconKind.Chapters,
                            label = "粘贴 JSON",
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.openEditorNew() },
                        )
                        SourceActionButton(
                            icon = ComicsIconKind.Source,
                            label = "示例模板",
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.showDemoTemplate() },
                        )
                    }
                }
                if (!state.loaded) {
                    item(key = "loading") {
                        Column(verticalArrangement = Arrangement.spacedBy(ComicsSpacing.sm)) {
                            repeat(2) {
                                SkeletonBlock(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(132.dp),
                                    shape = ComicsShapes.Panel,
                                )
                            }
                        }
                    }
                } else if (state.sources.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ComicsShapes.Panel)
                                .background(palette.surface)
                                .border(1.dp, palette.hairline, ComicsShapes.Panel)
                                .padding(horizontal = ComicsSpacing.lg, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            IconBadge(icon = ComicsIconKind.Source, size = 64.dp, iconSize = 28.dp)
                            Spacer(modifier = Modifier.height(ComicsSpacing.md))
                            Text(
                                text = "还没有导入图源",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.text,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "导入一份你自己编写或有权使用的图源 JSON 规则后，就可以在这里启用并搜索、阅读在线漫画。" +
                                    "也可以先点「示例模板」看看规则格式：它只使用占位域名 example.org，不指向任何真实站点。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.muted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    items(state.sources, key = { it.id }) { source ->
                        SourceCard(
                            source = source,
                            onToggle = { enabled -> viewModel.setSourceEnabled(source.id, enabled) },
                            onSearch = { viewModel.openOnlineSearch(source.id) },
                            onEdit = { viewModel.openEditorExisting(source.id) },
                            onDelete = { pendingDelete = source },
                        )
                    }
                }
            }
        }

        val editor = state.editor
        if (editor != null) {
            SourceEditorDialog(
                editor = editor,
                onTextChange = { viewModel.updateEditorText(it) },
                onSave = { viewModel.submitEditor() },
                onDismiss = { viewModel.closeEditor() },
            )
        }

        if (state.demoVisible) {
            DemoTemplateDialog(
                onUseTemplate = { viewModel.newFromTemplate() },
                onDismiss = { viewModel.closeDemoTemplate() },
            )
        }

        pendingDelete?.let { target ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                containerColor = palette.surface,
                shape = ComicsShapes.Hero,
                title = { Text(text = "删除图源", color = palette.text) },
                text = {
                    Text(
                        text = "确定删除图源「${target.name}」吗？已加入书架的在线漫画会保留，但未下载的章节将无法继续加载；已下载的离线章节仍可阅读。此操作不会删除系统里的 JSON 文件。",
                        color = palette.muted,
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingDelete = null
                            viewModel.deleteSource(target.id)
                        },
                    ) {
                        Text(text = "删除", color = palette.danger)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text(text = "取消", color = palette.text)
                    }
                },
            )
        }
    }
}

@Composable
private fun NetworkNoticeCard() {
    val palette = LocalComicsPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ComicsShapes.Panel)
            .background(palette.accentSoft)
            .padding(ComicsSpacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(palette.accent),
                contentAlignment = Alignment.Center,
            ) {
                ComicsIcon(
                    kind = ComicsIconKind.Source,
                    contentDescription = null,
                    tint = palette.onAccent,
                    size = 13.dp,
                )
            }
            Spacer(modifier = Modifier.width(ComicsSpacing.xs))
            Text(
                text = "联网说明",
                style = MaterialTheme.typography.titleSmall,
                color = palette.onAccentSoft,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(modifier = Modifier.height(ComicsSpacing.xs))
        Text(
            text = "INTERNET 权限仅用于访问你自行添加的在线图源（搜索、加载封面与漫画图片）。" +
                "本应用不内置任何图源，不提供任何内容，也不会上传你的数据；本地漫画阅读全程离线。" +
                "请只导入你有权访问的规则，并遵守当地法律与站点条款。",
            style = MaterialTheme.typography.bodySmall,
            color = palette.onAccentSoft,
        )
    }
}

@Composable
private fun SourceActionButton(
    icon: ComicsIconKind,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Column(
        modifier = modifier
            .clip(ComicsShapes.Control)
            .background(palette.surface)
            .border(1.dp, palette.hairline, ComicsShapes.Control)
            .clickable(onClick = onClick)
            .padding(vertical = ComicsSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            ComicsIcon(kind = icon, contentDescription = null, tint = palette.accent, size = 17.dp)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = palette.text,
            maxLines = 1,
        )
    }
}

@Composable
private fun SourceCard(
    source: SourceSummary,
    onToggle: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ComicsShapes.Panel)
            .background(palette.surface)
            .border(1.dp, palette.hairline, ComicsShapes.Panel)
            .padding(ComicsSpacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (source.enabled) palette.accentSoft else palette.surfaceAlt),
                contentAlignment = Alignment.Center,
            ) {
                ComicsIcon(
                    kind = ComicsIconKind.Source,
                    contentDescription = null,
                    tint = if (source.enabled) palette.accent else palette.muted,
                    size = 21.dp,
                )
            }
            Spacer(modifier = Modifier.width(ComicsSpacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "版本 ${source.version} · ID ${source.id}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(ComicsSpacing.xs))
            ComicsSwitch(
                checked = source.enabled,
                onCheckedChange = onToggle,
            )
        }
        if (source.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(ComicsSpacing.sm))
            Text(
                text = source.description,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(ComicsSpacing.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(
                text = if (source.enabled) "已启用" else "已禁用",
                foreground = if (source.enabled) palette.onSuccessSoft else palette.muted,
                background = if (source.enabled) palette.successSoft else palette.surfaceAlt,
            )
            Spacer(modifier = Modifier.width(ComicsSpacing.xs))
            Text(
                text = if (source.enabled) "可搜索并加入书架" else "开启后才能搜索",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
            )
        }
        Spacer(modifier = Modifier.height(ComicsSpacing.sm))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.hairline),
        )
        Spacer(modifier = Modifier.height(ComicsSpacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ComicsSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceChipButton(
                label = "搜索",
                icon = ComicsIconKind.Search,
                foreground = if (source.enabled) palette.onAccentSoft else palette.muted,
                background = if (source.enabled) palette.accentSoft else palette.surfaceAlt,
                enabled = source.enabled,
                onClick = onSearch,
            )
            SourceChipButton(
                label = "编辑",
                icon = ComicsIconKind.Settings,
                foreground = palette.text,
                background = palette.surfaceAlt,
                onClick = onEdit,
            )
            Spacer(modifier = Modifier.weight(1f))
            SourceChipButton(
                label = "删除",
                icon = ComicsIconKind.Trash,
                foreground = palette.danger,
                background = Color.Transparent,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun SourceChipButton(
    label: String,
    icon: ComicsIconKind,
    foreground: Color,
    background: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .clip(ComicsShapes.Pill)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = ComicsSpacing.sm, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ComicsIcon(kind = icon, contentDescription = null, tint = foreground, size = 14.dp)
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = foreground,
            maxLines = 1,
        )
    }
}

@Composable
private fun SourceEditorDialog(
    editor: SourceEditorState,
    onTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        shape = ComicsShapes.Hero,
        title = { Text(text = editor.title, color = palette.text) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "粘贴自研 JSON 图源规则，保存前会完整校验格式与正则表达式。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(modifier = Modifier.height(ComicsSpacing.sm))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 260.dp)
                        .clip(ComicsShapes.Control)
                        .background(palette.surfaceAlt)
                        .border(1.dp, palette.hairline, ComicsShapes.Control)
                        .verticalScroll(rememberScrollState())
                        .padding(ComicsSpacing.sm),
                ) {
                    if (editor.text.isEmpty()) {
                        Text(
                            text = "{ \"format\": 1, ... }",
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            color = palette.muted,
                        )
                    }
                    BasicTextField(
                        value = editor.text,
                        onValueChange = onTextChange,
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = palette.text,
                        ),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (editor.error != null) {
                    Spacer(modifier = Modifier.height(ComicsSpacing.sm))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ComicsShapes.Chip)
                            .background(palette.danger.copy(alpha = 0.10f))
                            .border(1.dp, palette.danger.copy(alpha = 0.28f), ComicsShapes.Chip)
                            .padding(ComicsSpacing.sm),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ComicsIcon(
                                kind = ComicsIconKind.Close,
                                contentDescription = null,
                                tint = palette.danger,
                                size = 14.dp,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "校验未通过",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.danger,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = editor.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.danger,
                        )
                    }
                }
            }
        },
        confirmButton = {
            PillActionButton(
                label = if (editor.saving) "校验中…" else "校验并保存",
                enabled = !editor.saving,
                onClick = onSave,
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !editor.saving) {
                Text(text = "取消", color = palette.text)
            }
        },
    )
}

@Composable
private fun DemoTemplateDialog(
    onUseTemplate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalComicsPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        shape = ComicsShapes.Hero,
        title = { Text(text = SourceDemo.TEMPLATE_NAME, color = palette.text) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "以下只是图源规则的格式示例：地址全部是占位域名 example.org，不指向任何真实站点、不包含任何真实内容。" +
                        "应用不会自动导入它；如需使用请点「用模板新建」后改成你自己有权访问的图源，并承担相应责任。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(modifier = Modifier.height(ComicsSpacing.sm))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .clip(ComicsShapes.Control)
                        .background(palette.surfaceAlt)
                        .border(1.dp, palette.hairline, ComicsShapes.Control)
                        .verticalScroll(rememberScrollState())
                        .padding(ComicsSpacing.sm),
                ) {
                    Text(
                        text = SourceDemo.TEMPLATE_JSON.trim(),
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = palette.text,
                        ),
                    )
                }
            }
        },
        confirmButton = {
            PillActionButton(
                label = "用模板新建",
                onClick = onUseTemplate,
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "关闭", color = palette.text)
            }
        },
    )
}
