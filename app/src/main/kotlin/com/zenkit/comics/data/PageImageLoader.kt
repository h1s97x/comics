package com.zenkit.comics.data

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.PageSize
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** 按字节数计量的位图内存缓存，避免翻页与书架封面重复解码导致 OOM。 */
class PageBitmapCache(maxBytes: Int) {
    private val lru = object : LruCache<String, Bitmap>(maxBytes.coerceAtLeast(1 shl 20)) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(key: String): Bitmap? = lru.get(key)

    fun put(key: String, bitmap: Bitmap) {
        lru.put(key, bitmap)
    }

    fun evictBook(bookId: Long) {
        evictPrefix("$bookId:")
    }

    fun evictPrefix(prefix: String) {
        for (key in lru.snapshot().keys) {
            if (key.startsWith(prefix)) lru.remove(key)
        }
    }

    companion object {
        fun defaultFor(context: Context): PageBitmapCache {
            val maxMemory = Runtime.getRuntime().maxMemory()
            val budget = (maxMemory / 6).coerceIn(24L * 1024 * 1024, 96L * 1024 * 1024)
            return PageBitmapCache(budget.toInt())
        }
    }
}

/** 解码后的页面：位图与（本次新解码才有的）原始尺寸；命中内存缓存时 size 为 null。 */
data class LoadedPage(val bitmap: Bitmap, val size: PageSize? = null)

/** 页面与封面解码入口：先查内存缓存，未命中时按目标尺寸降采样解码；封面另外落盘为缩略图。 */
class PageImageLoader(
    context: Context,
    private val cache: PageBitmapCache = PageBitmapCache.defaultFor(context),
    private val coverThumbs: CoverThumbStore = CoverThumbStore(File(context.filesDir, "cover_thumbs")),
) {
    /**
     * @param materialize 来源每次 open 都会整条解压（RAR / 7Z）时传 true：只读一次整页字节再解码，
     * 避免"读边界 + 解码"两次解压。
     * @param crop 是否在解码后自动裁去页面四周纯色留白；缓存键包含该开关，切换设置不会读到旧图。
     */
    fun loadPage(
        bookId: Long,
        pageIndex: Int,
        reqW: Int,
        reqH: Int,
        materialize: Boolean = false,
        crop: Boolean = false,
        open: () -> InputStream,
    ): LoadedPage? {
        val key = "$bookId:page:$pageIndex:$reqW:$reqH:${if (crop) "c" else "n"}"
        cache.get(key)?.let { return LoadedPage(it) }
        val decoded = if (materialize) {
            val bytes = runCatching { open().use { it.readBytes() } }.getOrNull() ?: return null
            BitmapDecoding.decodeSampledWithSize({ ByteArrayInputStream(bytes) }, reqW, reqH)
        } else {
            BitmapDecoding.decodeSampledWithSize(open, reqW, reqH)
        } ?: return null
        val bitmap = if (crop) {
            BitmapCropping.crop(decoded.bitmap)?.also { runCatching { decoded.bitmap.recycle() } } ?: decoded.bitmap
        } else {
            decoded.bitmap
        }
        cache.put(key, bitmap)
        return LoadedPage(bitmap, decoded.size)
    }

    fun loadCover(book: Comic, reqW: Int, reqH: Int, sourceFactory: (Comic) -> ComicPageSource): Bitmap? {
        val key = "${book.id}:cover:$reqW:$reqH"
        cache.get(key)?.let { return it }
        val thumbFile = coverThumbs.localFile(book.sourcePath)
        decodeThumb(coverThumbs.read(thumbFile), reqW, reqH)?.let { bitmap ->
            cache.put(key, bitmap)
            return bitmap
        }
        val source = runCatching { sourceFactory(book) }.getOrNull() ?: return null
        val bitmap = try {
            val coverKey = source.coverKey ?: source.pages.firstOrNull() ?: return null
            runCatching {
                if (source.materializeOnOpen) {
                    val bytes = source.openEntry(coverKey).use { it.readBytes() }
                    BitmapDecoding.decodeSampled({ ByteArrayInputStream(bytes) }, reqW, reqH)
                } else {
                    BitmapDecoding.decodeSampled({ source.openEntry(coverKey) }, reqW, reqH)
                }
            }.getOrNull()
        } finally {
            runCatching { source.close() }
        } ?: return null
        cache.put(key, bitmap)
        saveThumb(thumbFile, bitmap)
        return bitmap
    }

    /** 用已下载好的图片字节解码封面（在线图源：先走磁盘缓存，再进内存缓存，并落盘缩略图）。 */
    fun loadCoverBytes(bookId: Long, reqW: Int, reqH: Int, open: () -> InputStream): Bitmap? {
        val key = "$bookId:cover:$reqW:$reqH"
        cache.get(key)?.let { return it }
        val thumbFile = coverThumbs.onlineFile(bookId, reqW, reqH)
        decodeThumb(coverThumbs.read(thumbFile), reqW, reqH)?.let { bitmap ->
            cache.put(key, bitmap)
            return bitmap
        }
        val bytes = runCatching { open().use { it.readBytes() } }.getOrNull() ?: return null
        val bitmap = BitmapDecoding.decodeSampled({ ByteArrayInputStream(bytes) }, reqW, reqH) ?: return null
        cache.put(key, bitmap)
        saveThumb(thumbFile, bitmap)
        return bitmap
    }

    /** 通用远程图片解码（搜索/详情封面等），按 [key] 与目标尺寸缓存。 */
    fun loadExternal(key: String, reqW: Int, reqH: Int, open: () -> InputStream): Bitmap? {
        val cacheKey = "ext:$key:$reqW:$reqH"
        cache.get(cacheKey)?.let { return it }
        val bytes = runCatching { open().use { it.readBytes() } }.getOrNull() ?: return null
        val bitmap = BitmapDecoding.decodeSampled({ ByteArrayInputStream(bytes) }, reqW, reqH) ?: return null
        cache.put(cacheKey, bitmap)
        return bitmap
    }

    fun evictBook(bookId: Long) {
        cache.evictBook(bookId)
    }

    /** 只清除某本漫画的封面缓存（内存 + 磁盘缩略图；书架「刷新封面」时使用，不动已读页面）。 */
    fun evictCover(book: Comic) {
        cache.evictPrefix("${book.id}:cover:")
        if (book.isOnline) {
            coverThumbs.clearOnline(book.id)
        } else {
            coverThumbs.clearLocal(book.sourcePath)
        }
    }

    /** 从磁盘缩略图解码封面；尺寸不符时降采样到目标尺寸。 */
    private fun decodeThumb(bytes: ByteArray?, reqW: Int, reqH: Int): Bitmap? {
        if (bytes == null) return null
        return runCatching { BitmapDecoding.decodeSampled({ ByteArrayInputStream(bytes) }, reqW, reqH) }.getOrNull()
    }

    /** 将解码后的封面以 JPEG 写入磁盘缩略图缓存；失败不影响显示。 */
    private fun saveThumb(file: File?, bitmap: Bitmap) {
        if (file == null) return
        runCatching {
            val bytes = ByteArrayOutputStream().use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, THUMB_QUALITY, out)) return
                out.toByteArray()
            }
            coverThumbs.write(file, bytes)
        }
    }

    companion object {
        private const val THUMB_QUALITY = 85
    }
}
