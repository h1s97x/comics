package com.zenkit.comics.domain

/** 预加载目标：页面下标，以及解码宽度是否为半屏（双页拼合中的单页只占半屏宽）。 */
data class PreloadTarget(val pageIndex: Int, val halfWidth: Boolean)

/**
 * 预加载窗口：以当前阅读位置为基准，按「由近到远」给出应提前解码的页面（不含当前页）。
 * 向前多看几页（阅读主方向），向后少看一页，兼顾翻页流畅与内存占用。
 */
object PreloadWindow {
    const val AHEAD = 3
    const val BEHIND = 1

    /** 单页序列（卷轴模式）：当前页之后的 ahead 页与之前的 behind 页，越界自动截断。 */
    fun neighbors(current: Int, pageCount: Int, ahead: Int = AHEAD, behind: Int = BEHIND): List<Int> {
        if (pageCount <= 0 || current !in 0 until pageCount) return emptyList()
        val result = ArrayList<Int>(ahead.coerceAtLeast(0) + behind.coerceAtLeast(0))
        for (offset in 1..ahead) {
            val index = current + offset
            if (index < pageCount) result.add(index)
        }
        for (offset in 1..behind) {
            val index = current - offset
            if (index >= 0) result.add(index)
        }
        return result
    }

    /** 翻页模式：预取下 ahead 个与上 behind 个展示单元内的页面；双页单元的页面标记为半宽解码。 */
    fun forSpreads(
        spreads: List<Spread>,
        currentSpread: Int,
        ahead: Int = AHEAD,
        behind: Int = BEHIND,
    ): List<PreloadTarget> {
        if (spreads.isEmpty()) return emptyList()
        val center = currentSpread.coerceIn(0, spreads.lastIndex)
        val targets = ArrayList<PreloadTarget>()
        fun add(spread: Spread) {
            val halfWidth = spread.pages.size > 1
            spread.pages.forEach { page -> targets.add(PreloadTarget(pageIndex = page, halfWidth = halfWidth)) }
        }
        for (offset in 1..ahead) {
            val spread = spreads.getOrNull(center + offset) ?: break
            add(spread)
        }
        for (offset in 1..behind) {
            val spread = spreads.getOrNull(center - offset) ?: break
            add(spread)
        }
        return targets
    }

    /** 卷轴模式的预加载目标：统一整宽解码。 */
    fun scrollTargets(current: Int, pageCount: Int, ahead: Int = AHEAD, behind: Int = BEHIND): List<PreloadTarget> =
        neighbors(current, pageCount, ahead, behind).map { PreloadTarget(pageIndex = it, halfWidth = false) }
}
