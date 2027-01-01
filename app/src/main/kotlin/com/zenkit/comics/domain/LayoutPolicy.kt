package com.zenkit.comics.domain

/**
 * 平板 / 横屏布局策略：
 * - 书架按可用宽度决定列数（手机 2 列，大屏逐步加列，最多 5 列）；
 * - 横屏单页模式可自动切换为双页拼合（宽图仍独占一屏）。
 */
object LayoutPolicy {
    fun shelfColumns(widthDp: Float): Int = when {
        widthDp < 600f -> 2
        widthDp < 840f -> 3
        widthDp < 1200f -> 4
        else -> 5
    }

    fun isLandscape(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp

    fun effectiveReadingMode(
        mode: ReadingMode,
        isLandscape: Boolean,
        landscapeDoublePage: Boolean,
    ): ReadingMode = if (mode == ReadingMode.SINGLE && isLandscape && landscapeDoublePage) {
        ReadingMode.DOUBLE
    } else {
        mode
    }
}
