package com.zenkit.comics.data

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import com.zenkit.comics.domain.Comic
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
        val prefix = "$bookId:"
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

/** 页面与封面解码入口：先查内存缓存，未命中时按目标尺寸降采样解码。 */
class PageImageLoader(
    context: Context,
    private val cache: PageBitmapCache = PageBitmapCache.defaultFor(context),
) {
    fun loadPage(
        bookId: Long,
        pageIndex: Int,
        reqW: Int,
        reqH: Int,
        open: () -> InputStream,
    ): Bitmap? {
        val key = "$bookId:page:$pageIndex:$reqW:$reqH"
        cache.get(key)?.let { return it }
        val bitmap = BitmapDecoding.decodeSampled(open, reqW, reqH) ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    fun loadCover(book: Comic, reqW: Int, reqH: Int, sourceFactory: (Comic) -> ComicPageSource): Bitmap? {
        val key = "${book.id}:cover:$reqW:$reqH"
        cache.get(key)?.let { return it }
        val source = runCatching { sourceFactory(book) }.getOrNull() ?: return null
        val bitmap = try {
            val coverKey = source.coverKey ?: source.pages.firstOrNull() ?: return null
            runCatching {
                BitmapDecoding.decodeSampled({ source.openEntry(coverKey) }, reqW, reqH)
            }.getOrNull()
        } finally {
            runCatching { source.close() }
        } ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    fun evictBook(bookId: Long) {
        cache.evictBook(bookId)
    }
}
