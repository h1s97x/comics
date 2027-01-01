package com.zenkit.comics.domain

/** 应用主题模式。 */
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
}

/** 阅读模式：单页、双页拼合、纵向卷轴。 */
enum class ReadingMode(val label: String) {
    SINGLE("单页"),
    DOUBLE("双页"),
    SCROLL("纵向卷轴"),
}

/** 翻页方向：向东（从左到右，LTR）与向西（从右到左，日漫 RTL）。 */
enum class ReadingDirection(val label: String) {
    LTR("从左到右"),
    RTL("从右到左"),
}

/** 阅读页背景色。 */
enum class ReaderBackground(val label: String, val argb: Long) {
    BLACK("黑色", 0xFF000000),
    DARK_GRAY("深灰", 0xFF1D1D22),
    WHITE("白色", 0xFFFFFFFF),
}

/** 阅读页设置（持久化）。 */
data class ReaderSettings(
    val readingMode: ReadingMode = ReadingMode.SINGLE,
    val direction: ReadingDirection = ReadingDirection.LTR,
    val webtoonGap: Boolean = true,
    val background: ReaderBackground = ReaderBackground.BLACK,
    val keepScreenOn: Boolean = true,
    /** 双页拼合时第一页（封面）单独占一屏。 */
    val doublePageCover: Boolean = false,
    /** 屏幕亮度系数：1 为系统原亮度，越低通过黑色遮罩压暗。 */
    val brightness: Float = 1f,
    /** 阅读时用音量键翻页（音量上 = 上一页，音量下 = 下一页）。 */
    val volumeKeys: Boolean = false,
    /** 页面手动旋转角度（对所有页面生效）。 */
    val pageRotation: PageRotation = PageRotation.NONE,
    /** 自动裁去页面四周纯色留白（白边 / 黑边）。 */
    val cropMargins: Boolean = false,
    /** 横屏时单页模式自动按双页拼合显示（宽图仍独占一屏）。 */
    val landscapeDoublePage: Boolean = true,
) {
    companion object {
        const val MIN_BRIGHTNESS = 0.2f

        fun clampBrightness(value: Float): Float = value.coerceIn(MIN_BRIGHTNESS, 1f)
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val shelfSort: ShelfSort = ShelfSort.RECENT_READ,
    val reader: ReaderSettings = ReaderSettings(),
)
