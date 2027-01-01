package com.zenkit.comics.data

import android.graphics.Bitmap
import com.zenkit.comics.domain.CropDetector
import com.zenkit.comics.domain.CropRect

/** 位图裁边实现：逐行 / 逐列读取像素，用 [CropDetector] 求出裁切区域后生成新位图。 */
object BitmapCropping {
    /** 判定背景色时每隔多少像素抽样（大图降采样检测，避免逐像素遍历过慢）。 */
    private const val SAMPLE_STEP = 4

    fun crop(bitmap: Bitmap, tolerance: Int = CropDetector.DEFAULT_TOLERANCE): Bitmap? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 16 || height < 16) return null
        val rect = detectBitmapRect(bitmap, tolerance) ?: return null
        return runCatching {
            Bitmap.createBitmap(bitmap, rect.left, rect.top, rect.width, rect.height)
        }.getOrNull()
    }

    private fun detectBitmapRect(bitmap: Bitmap, tolerance: Int): CropRect? {
        val width = bitmap.width
        val height = bitmap.height
        val step = maxOf(1, SAMPLE_STEP)
        val row = IntArray(width)
        val column = IntArray(height)
        fun pixelAt(x: Int, y: Int): Int = bitmap.getPixel(x, y)
        val bg = pixelAt(0, 0)
        val corners = intArrayOf(pixelAt(width - 1, 0), pixelAt(0, height - 1), pixelAt(width - 1, height - 1))
        if (corners.any { !CropDetector.similar(it, bg, tolerance) }) return null

        fun rowIsBg(y: Int): Boolean {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            var x = 0
            while (x < width) {
                if (!CropDetector.similar(row[x], bg, tolerance)) return false
                x += step
            }
            return true
        }

        fun columnIsBg(x: Int): Boolean {
            bitmap.getPixels(column, 0, 1, x, 0, 1, height)
            var y = 0
            while (y < height) {
                if (!CropDetector.similar(column[y], bg, tolerance)) return false
                y += step
            }
            return true
        }

        var top = 0
        while (top < height && rowIsBg(top)) top++
        if (top >= height) return null
        var bottom = height - 1
        while (bottom > top && rowIsBg(bottom)) bottom--

        var left = 0
        while (left < width && columnIsBg(left)) left++
        if (left >= width) return null
        var right = width - 1
        while (right > left && columnIsBg(right)) right--

        val rect = CropRect(left = left, top = top, right = right + 1, bottom = bottom + 1)
        if (rect.left == 0 && rect.top == 0 && rect.right == width && rect.bottom == height) return null
        val maxCutX = (width * CropDetector.MAX_CROP_RATIO).toInt()
        val maxCutY = (height * CropDetector.MAX_CROP_RATIO).toInt()
        if (left > maxCutX || width - rect.right > maxCutX) return null
        if (top > maxCutY || height - rect.bottom > maxCutY) return null
        return rect.takeIf { it.width > 0 && it.height > 0 }
    }
}
