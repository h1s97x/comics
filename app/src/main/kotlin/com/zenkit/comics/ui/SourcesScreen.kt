package com.zenkit.comics.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenkit.comics.domain.source.SourceDemo
import com.zenkit.comics.domain.source.SourceSummary
import com.zenkit.comics.ui.components.ComicsIcon
import com.zenkit.comics.ui.components.ComicsIconKind
import com.zenkit.comics.ui.theme.ComicsShapes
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
                    .padding(start = 10.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourceCircleButton(icon = ComicsIconKind.Back, label = "返回书架", onClick = onBack)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "图源",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.text,
                    )
                    Text(
                        text = "在线图源管理 · 已导入 ${state.sources.size} 个",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "notice") { NetworkNoticeCard() }
                item(key = "actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                        Text(
                            text = "正在读取图源列表…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                        )
                    }
                } else if (state.sources.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ComicsShapes.Panel)
                                .background(palette.surface)
                                .padding(18.dp),
                        ) {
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
            .padding(16.dp),
    ) {
        Text(
            text = "联网说明",
            style = MaterialTheme.typography.titleSmall,
            color = palette.onAccentSoft,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(6.dp))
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
private fun SourceCircleButton(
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
private fun SourceActionButton(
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
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        ComicsIcon(kind = icon, contentDescription = null, tint = palette.accent, size = 17.dp)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "id ${source.id} · 版本 ${source.version} · ${if (source.enabled) "已启用" else "已禁用"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = source.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onAccent,
                    checkedTrackColor = palette.accent,
                ),
            )
        }
        if (source.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = source.description,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onSearch, enabled = source.enabled) {
                Text(
                    text = "搜索",
                    color = if (source.enabled) palette.accent else palette.muted,
                )
            }
            TextButton(onClick = onEdit) {
                Text(text = "编辑", color = palette.text)
            }
            TextButton(onClick = onDelete) {
                Text(text = "删除", color = palette.danger)
            }
        }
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
        title = { Text(text = editor.title, color = palette.text) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "粘贴自研 JSON 图源规则，保存前会完整校验格式与正则表达式。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 260.dp)
                        .clip(ComicsShapes.Control)
                        .background(palette.surfaceAlt)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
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
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = editor.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.danger,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !editor.saving) {
                Text(
                    text = if (editor.saving) "校验中…" else "校验并保存",
                    color = if (editor.saving) palette.muted else palette.accent,
                )
            }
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
        title = { Text(text = SourceDemo.TEMPLATE_NAME, color = palette.text) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "以下只是图源规则的格式示例：地址全部是占位域名 example.org，不指向任何真实站点、不包含任何真实内容。" +
                        "应用不会自动导入它；如需使用请点「用模板新建」后改成你自己有权访问的图源，并承担相应责任。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .clip(ComicsShapes.Control)
                        .background(palette.surfaceAlt)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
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
            TextButton(onClick = onUseTemplate) {
                Text(text = "用模板新建", color = palette.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "关闭", color = palette.text)
            }
        },
    )
}
