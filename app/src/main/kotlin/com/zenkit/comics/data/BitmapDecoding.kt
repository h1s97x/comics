package com.zenkit.comics.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.zenkit.comics.domain.PageSize
import com.zenkit.comics.domain.SampleSizePolicy
import java.io.InputStream

/** 解码结果：降采样后的位图与原始图片尺寸。 */
data class DecodedImage(val bitmap: Bitmap, val size: PageSize)

/** 解码图片尺寸与按目标尺寸降采样后的位图。每次打开都返回新的输入流，便于先读边界再解码。 */
object BitmapDecoding {
    fun decodeBounds(open: () -> InputStream): PageSize? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { open().use { BitmapFactory.decodeStream(it, null, options) } }.getOrNull()
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        return PageSize(options.outWidth, options.outHeight)
    }

    fun decodeSampled(
        open: () -> InputStream,
        reqW: Int,
        reqH: Int,
        maxPixels: Int = SampleSizePolicy.DEFAULT_MAX_PIXELS,
    ): Bitmap? = decodeSampledWithSize(open, reqW, reqH, maxPixels)?.bitmap

    /** 与 [decodeSampled] 相同，但同时返回原始尺寸，供阅读器记录页面宽高（懒加载尺寸用）。 */
    fun decodeSampledWithSize(
        open: () -> InputStream,
        reqW: Int,
        reqH: Int,
        maxPixels: Int = SampleSizePolicy.DEFAULT_MAX_PIXELS,
    ): DecodedImage? {
        val bounds = decodeBounds(open) ?: return null
        val sample = SampleSizePolicy.compute(bounds.width, bounds.height, reqW, reqH, maxPixels)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = runCatching { open().use { BitmapFactory.decodeStream(it, null, options) } }.getOrNull() ?: return null
        return DecodedImage(bitmap, bounds)
    }
}
