package com.zenkit.comics.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zenkit.comics.ui.theme.ComicsMotion
import com.zenkit.comics.ui.theme.ComicsShapes
import com.zenkit.comics.ui.theme.ComicsSpacing
import com.zenkit.comics.ui.theme.LocalComicsPalette

/** 顶栏圆形图标按钮：浅色底 + 细描边，阅读器内可传深色半透明底。 */
@Composable
fun CircleIconButton(
    icon: ComicsIconKind,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    container: Color = LocalComicsPalette.current.surface,
    tint: Color = LocalComicsPalette.current.text,
    bordered: Boolean = true,
) {
    val palette = LocalComicsPalette.current
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(container)
            .then(if (bordered) Modifier.border(1.dp, palette.hairline, CircleShape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        ComicsIcon(kind = icon, contentDescription = label, tint = tint, size = 20.dp)
    }
}

/** 主 / 次操作胶囊按钮：主按钮填充强调色，次按钮填充浅色轨道。 */
@Composable
fun PillActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    icon: ComicsIconKind? = null,
) {
    val palette = LocalComicsPalette.current
    val background = when {
        !enabled -> palette.surfaceAlt
        primary -> palette.accent
        else -> palette.surfaceAlt
    }
    val foreground = when {
        !enabled -> palette.muted
        primary -> palette.onAccent
        else -> palette.text
    }
    Row(
        modifier = modifier
            .clip(ComicsShapes.Pill)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            ComicsIcon(kind = icon, contentDescription = null, tint = foreground, size = 16.dp)
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = foreground,
            maxLines = 1,
        )
    }
}

/** 统一样式的开关：开启为强调色轨道，关闭为浅色轨道 + 细描边。 */
@Composable
fun ComicsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalComicsPalette.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = palette.onAccent,
            checkedTrackColor = palette.accent,
            checkedBorderColor = palette.accent,
            uncheckedThumbColor = palette.muted,
            uncheckedTrackColor = palette.surfaceAlt,
            uncheckedBorderColor = palette.hairline,
            disabledCheckedTrackColor = palette.accent.copy(alpha = 0.4f),
            disabledUncheckedTrackColor = palette.surfaceAlt,
        ),
    )
}

/** 统一滑块：强调色已选进度 + 浅色未选轨道；onDark 用于阅读器深色控制层。 */
@Composable
fun ComicsSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)?,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onDark: Boolean = false,
    enabled: Boolean = true,
) {
    val palette = LocalComicsPalette.current
    val inactive = if (onDark) Color.White.copy(alpha = 0.24f) else palette.surfaceAlt
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        enabled = enabled,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = palette.accent,
            activeTrackColor = palette.accent,
            inactiveTrackColor = inactive,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
            disabledThumbColor = palette.muted,
            disabledActiveTrackColor = palette.muted.copy(alpha = 0.4f),
            disabledInactiveTrackColor = inactive.copy(alpha = 0.5f),
        ),
    )
}

/** 状态胶囊：已启用（绿）、已禁用（灰）、在线（橙）等状态标识。 */
@Composable
fun StatusPill(
    text: String,
    foreground: Color,
    background: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = foreground,
        maxLines = 1,
        modifier = modifier
            .clip(ComicsShapes.Pill)
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** 分组小标题：设置对话框与图源页的分组文字。 */
@Composable
fun GroupLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalComicsPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = palette.muted,
        modifier = modifier.padding(start = ComicsSpacing.xxs, bottom = ComicsSpacing.xs),
    )
}

/** 分组卡片容器：surface 底、22dp 圆角、1px 细描边，内部放若干设置行。 */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalComicsPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(ComicsShapes.Panel)
            .background(palette.surface)
            .border(1.dp, palette.hairline, ComicsShapes.Panel)
            .padding(horizontal = ComicsSpacing.md, vertical = ComicsSpacing.xxs),
        content = content,
    )
}

/** 卡片内的开关行：左侧标题 + 说明，右侧统一开关。 */
@Composable
fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalComicsPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = ComicsSpacing.sm),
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
        Spacer(modifier = Modifier.width(ComicsSpacing.sm))
        ComicsSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 卡片内的单选行：选中时浅橙底 + 勾选图标。 */
@Composable
fun OptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val palette = LocalComicsPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(ComicsShapes.Chip)
            .background(if (selected) palette.accentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = ComicsSpacing.sm, vertical = ComicsSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) palette.onAccentSoft else palette.text,
                maxLines = 1,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) palette.onAccentSoft else palette.muted,
                    maxLines = 2,
                )
            }
        }
        if (selected) {
            ComicsIcon(
                kind = ComicsIconKind.Check,
                contentDescription = "已选中",
                tint = palette.onAccentSoft,
                size = 18.dp,
            )
        }
    }
}

/** 脉冲占位块：加载骨架屏与图片占位共用的柔和呼吸动画。 */
@Composable
fun SkeletonBlock(
    modifier: Modifier = Modifier,
    shape: Shape = ComicsShapes.Control,
) {
    val palette = LocalComicsPalette.current
    val transition = rememberInfiniteTransition(label = "skeleton")
    val pulse by transition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = ComicsMotion.Easing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.surfaceAlt)
            .alpha(pulse),
    )
}

/** 空态 / 错误态图标底圈：浅橙圆底 + 强调色图标。 */
@Composable
fun IconBadge(
    icon: ComicsIconKind,
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    iconSize: Dp = 34.dp,
) {
    val palette = LocalComicsPalette.current
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.accentSoft),
        contentAlignment = Alignment.Center,
    ) {
        ComicsIcon(kind = icon, contentDescription = null, tint = palette.accent, size = iconSize)
    }
}
