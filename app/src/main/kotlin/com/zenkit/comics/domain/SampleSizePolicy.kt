package com.zenkit.comics.domain

/** 按屏幕尺寸计算 BitmapFactory 降采样倍率（2 的幂），在保证清晰度的前提下控制单张解码内存。 */
object SampleSizePolicy {
    /** 单张解码位图的最大像素数（约 32MB 的 ARGB_8888 位图）。 */
    const val DEFAULT_MAX_PIXELS = 8_000_000

    /**
     * @param reqW 目标宽度（像素）；<= 0 表示不约束宽度
     * @param reqH 目标高度（像素）；<= 0 表示不约束高度（如卷轴模式只约束宽度）
     * @return 2 的幂降采样倍率。同时给出宽高时按 Fit 显示语义：任一维仍不小于目标即可继续减半，
     *   避免横图在竖屏上被过度降采样、竖图白白占用内存。
     */
    fun compute(
        srcW: Int,
        srcH: Int,
        reqW: Int,
        reqH: Int,
        maxPixels: Int = DEFAULT_MAX_PIXELS,
    ): Int {
        if (srcW <= 0 || srcH <= 0) return 1
        var sample = 1
        if (reqW > 0 || reqH > 0) {
            while (true) {
                val next = sample * 2
                val w = srcW / next
                val h = srcH / next
                val dimensionOk = when {
                    reqW > 0 && reqH > 0 -> w >= reqW || h >= reqH
                    reqW > 0 -> w >= reqW
                    else -> h >= reqH
                }
                if (dimensionOk) sample = next else break
            }
        }
        if (maxPixels > 0) {
            while (sample < (1 shl 16)) {
                val w = (srcW / sample).coerceAtLeast(1)
                val h = (srcH / sample).coerceAtLeast(1)
                if (w.toLong() * h.toLong() <= maxPixels) break
                sample *= 2
            }
        }
        return sample
    }
}
