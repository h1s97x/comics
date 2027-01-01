package com.zenkit.comics.domain

/** 裁边结果（原图像素坐标，right / bottom 为开区间）。 */
data class CropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left

    val height: Int get() = bottom - top

    val isFullImage: Boolean get() = left == 0 && top == 0
}

/**
 * 去白边 / 黑边：以四角像素作为背景色，从四条边向内找第一行 / 第一列非背景像素，
 * 裁掉四周纯色留白。四角颜色不一致（照片、渐变、满版图）或没有可裁区域时返回 null。
 */
object CropDetector {
    /** 每通道容差（0–255），用于判断是否与背景色一致。 */
    const val DEFAULT_TOLERANCE = 24

    /** 最多裁掉原图对应边长的比例，避免误裁只剩一小条。 */
    const val MAX_CROP_RATIO = 0.45f

    fun detect(
        pixels: IntArray,
        width: Int,
        height: Int,
        tolerance: Int = DEFAULT_TOLERANCE,
        step: Int = 1,
    ): CropRect? {
        if (width <= 1 || height <= 1) return null
        if (pixels.size < width * height) return null
        val stride = step.coerceAtLeast(1)
        val bg = pixels[0]
        if (!similar(pixels[width - 1], bg, tolerance)) return null
        if (!similar(pixels[(height - 1) * width], bg, tolerance)) return null
        if (!similar(pixels[height * width - 1], bg, tolerance)) return null

        var top = 0
        while (top < height && rowIsBackground(pixels, width, top, bg, tolerance, stride)) top++
        if (top >= height) return null
        var bottom = height - 1
        while (bottom > top && rowIsBackground(pixels, width, bottom, bg, tolerance, stride)) bottom--

        var left = 0
        while (left < width && columnIsBackground(pixels, width, height, left, bg, tolerance, stride)) left++
        if (left >= width) return null
        var right = width - 1
        while (right > left && columnIsBackground(pixels, width, height, right, bg, tolerance, stride)) right--

        val rect = CropRect(left = left, top = top, right = right + 1, bottom = bottom + 1)
        if (rect.left == 0 && rect.top == 0 && rect.right == width && rect.bottom == height) return null
        val maxCutX = (width * MAX_CROP_RATIO).toInt()
        val maxCutY = (height * MAX_CROP_RATIO).toInt()
        if (left > maxCutX || width - rect.right > maxCutX) return null
        if (top > maxCutY || height - rect.bottom > maxCutY) return null
        if (rect.width <= 0 || rect.height <= 0) return null
        return rect
    }

    private fun rowIsBackground(
        pixels: IntArray,
        width: Int,
        y: Int,
        bg: Int,
        tolerance: Int,
        step: Int,
    ): Boolean {
        val offset = y * width
        var x = 0
        while (x < width) {
            if (!similar(pixels[offset + x], bg, tolerance)) return false
            x += step
        }
        return true
    }

    private fun columnIsBackground(
        pixels: IntArray,
        width: Int,
        height: Int,
        x: Int,
        bg: Int,
        tolerance: Int,
        step: Int,
    ): Boolean {
        var y = 0
        while (y < height) {
            if (!similar(pixels[y * width + x], bg, tolerance)) return false
            y += step
        }
        return true
    }

    /** 按通道比较两个 ARGB 像素是否相近。 */
    fun similar(a: Int, b: Int, tolerance: Int): Boolean {
        val da = ((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF)
        val db = ((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF)
        val dc = (a and 0xFF) - (b and 0xFF)
        val maxDiff = maxOf(kotlin.math.abs(da), kotlin.math.abs(db), kotlin.math.abs(dc))
        return maxDiff <= tolerance
    }
}
