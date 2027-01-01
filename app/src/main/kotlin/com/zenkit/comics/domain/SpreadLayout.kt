package com.zenkit.comics.domain

/** 跨页（宽图）判定：宽高比达到该阈值时视为跨页图，双页拼合时独占整行。 */
const val WIDE_PAGE_RATIO = 1.15f

data class PageSize(val width: Int, val height: Int) {
    val isWide: Boolean get() = width > 0 && height > 0 && width >= height * WIDE_PAGE_RATIO
}

/** 一个展示单元：单页或双页拼合，pages 按阅读顺序排列。 */
data class Spread(val pages: List<Int>)

/** 把页面序列按阅读模式编排成翻页单元。单页 / 卷轴每页一个单元；双页拼合时宽图单独占整行。 */
object SpreadLayout {
    /**
     * @param coverAlone 双页拼合时第一页（通常是封面）单独占一屏，从第二页起再两两配对。
     */
    fun build(
        pageCount: Int,
        sizes: List<PageSize?>,
        mode: ReadingMode,
        coverAlone: Boolean = false,
    ): List<Spread> {
        if (pageCount <= 0) return emptyList()
        if (mode != ReadingMode.DOUBLE) return (0 until pageCount).map { Spread(listOf(it)) }
        val spreads = ArrayList<Spread>(pageCount)
        var index = 0
        if (coverAlone && pageCount > 1) {
            spreads += Spread(listOf(0))
            index = 1
        }
        while (index < pageCount) {
            if (sizes.getOrNull(index)?.isWide == true) {
                spreads += Spread(listOf(index))
                index++
                continue
            }
            val next = index + 1
            val nextUsable = next < pageCount && sizes.getOrNull(next)?.isWide != true
            if (nextUsable) {
                spreads += Spread(listOf(index, next))
                index += 2
            } else {
                spreads += Spread(listOf(index))
                index++
            }
        }
        return spreads
    }

    /** 找到包含指定页的单元下标；越界时落到最近的单元。 */
    fun spreadIndexOfPage(spreads: List<Spread>, page: Int): Int {
        if (spreads.isEmpty()) return 0
        val found = spreads.indexOfFirst { page in it.pages }
        if (found >= 0) return found
        return if (page < spreads.first().pages.first()) 0 else spreads.lastIndex
    }

    /** 双页拼合时的左右摆放顺序：RTL 时第一页在右侧（列在最后）。 */
    fun displayOrder(spread: Spread, direction: ReadingDirection): List<Int> =
        if (direction == ReadingDirection.RTL) spread.pages.reversed() else spread.pages
}
