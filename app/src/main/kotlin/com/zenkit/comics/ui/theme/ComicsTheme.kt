package com.zenkit.comics.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenkit.common.designsystem.ZenKitColors
import com.zenkit.common.designsystem.ZenKitTheme

data class ComicsPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val danger: Color,
    val success: Color,
    val successSoft: Color,
    val onSuccessSoft: Color,
    val hairline: Color,
    val scrim: Color,
    val snackbar: Color,
    val onSnackbar: Color,
)

fun lightComicsPalette(): ComicsPalette = ComicsPalette(
    isDark = false,
    background = ZenKitColors.LightBackground,
    surface = ZenKitColors.LightSurface,
    surfaceAlt = Color(0xFFEDEDEF),
    text = ZenKitColors.LightText,
    muted = Color(0xFF86868B),
    accent = ZenKitColors.Accent,
    onAccent = ZenKitColors.OnAccent,
    accentSoft = Color(0xFFFFF0E1),
    onAccentSoft = Color(0xFFB45200),
    danger = Color(0xFFE0453C),
    success = Color(0xFF1F8A54),
    successSoft = Color(0xFFE3F4EA),
    onSuccessSoft = Color(0xFF166B41),
    hairline = Color(0x12000000),
    scrim = Color(0x59000000),
    snackbar = Color(0xFF2C2C30),
    onSnackbar = Color(0xFFFFFFFF),
)

fun darkComicsPalette(): ComicsPalette = ComicsPalette(
    isDark = true,
    background = ZenKitColors.DarkBackground,
    surface = ZenKitColors.DarkSurface,
    surfaceAlt = Color(0xFF333338),
    text = ZenKitColors.DarkText,
    muted = Color(0xFF9A9AA0),
    accent = ZenKitColors.DarkAccent,
    onAccent = ZenKitColors.OnAccent,
    accentSoft = Color(0xFF3A2717),
    onAccentSoft = Color(0xFFFFB877),
    danger = Color(0xFFFF6B61),
    success = Color(0xFF57C98A),
    successSoft = Color(0xFF1C3527),
    onSuccessSoft = Color(0xFF8FE0B0),
    hairline = Color(0x1FFFFFFF),
    scrim = Color(0x99000000),
    snackbar = Color(0xFFEDEDF0),
    onSnackbar = Color(0xFF1A1A1C),
)

val LocalComicsPalette = staticCompositionLocalOf { lightComicsPalette() }

/** 圆角规格：卡片、控件、封面各有固定档位，避免各页随手取数。 */
object ComicsShapes {
    val Pill = RoundedCornerShape(50)
    val Hero = RoundedCornerShape(28.dp)
    val Panel = RoundedCornerShape(22.dp)
    val Control = RoundedCornerShape(16.dp)
    val Cover = RoundedCornerShape(12.dp)
    val Thumb = RoundedCornerShape(10.dp)
    val Chip = RoundedCornerShape(12.dp)
}

/** 间距规格（dp）：屏幕边距 20、卡片内边距 16、栅格间隔 14。 */
object ComicsSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 28.dp
}

/** 动效规格（毫秒）：控制层显隐用 Medium，颜色与按压反馈用 Fast。 */
object ComicsMotion {
    const val FAST = 140
    const val MEDIUM = 240
    const val SLOW = 360
    val Easing = FastOutSlowInEasing
}

private val ComicsTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    ),
)

private fun lightScheme(p: ComicsPalette) = lightColorScheme(
    primary = p.accent,
    onPrimary = p.onAccent,
    primaryContainer = p.accentSoft,
    onPrimaryContainer = p.onAccentSoft,
    secondary = p.accent,
    onSecondary = p.onAccent,
    secondaryContainer = p.accentSoft,
    onSecondaryContainer = p.onAccentSoft,
    background = p.background,
    onBackground = p.text,
    surface = p.surface,
    onSurface = p.text,
    surfaceVariant = p.surfaceAlt,
    onSurfaceVariant = p.muted,
    outline = p.muted,
    outlineVariant = p.hairline,
    error = p.danger,
    onError = Color.White,
    scrim = p.scrim,
)

private fun darkScheme(p: ComicsPalette) = darkColorScheme(
    primary = p.accent,
    onPrimary = p.onAccent,
    primaryContainer = p.accentSoft,
    onPrimaryContainer = p.onAccentSoft,
    secondary = p.accent,
    onSecondary = p.onAccent,
    secondaryContainer = p.accentSoft,
    onSecondaryContainer = p.onAccentSoft,
    background = p.background,
    onBackground = p.text,
    surface = p.surface,
    onSurface = p.text,
    surfaceVariant = p.surfaceAlt,
    onSurfaceVariant = p.muted,
    outline = p.muted,
    outlineVariant = p.hairline,
    error = p.danger,
    onError = Color.White,
    scrim = p.scrim,
)

@Composable
fun ComicsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    ZenKitTheme(darkTheme = darkTheme) {
        val palette = if (darkTheme) darkComicsPalette() else lightComicsPalette()
        val scheme = if (darkTheme) darkScheme(palette) else lightScheme(palette)
        MaterialTheme(
            colorScheme = scheme,
            typography = ComicsTypography,
        ) {
            CompositionLocalProvider(
                LocalComicsPalette provides palette,
                content = content,
            )
        }
    }
}
