package com.zenkit.comics.data.online

import com.zenkit.comics.domain.source.HttpFetcher
import com.zenkit.comics.domain.source.HttpNetworkException
import com.zenkit.comics.domain.source.HttpRequest
import com.zenkit.comics.domain.source.HttpStatusMessages
import com.zenkit.comics.domain.source.SourceChapter
import com.zenkit.comics.domain.source.SourceComicDetail
import com.zenkit.comics.domain.source.SourceImage
import com.zenkit.comics.domain.source.SourceRequestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/** 已下载到本地的离线章节：章节信息 + 图片地址与请求头 + 保存时间。 */
data class OfflineChapter(
    val chapter: SourceChapter,
    val detailUrl: String?,
    val images: List<SourceImage>,
    val savedAt: Long,
)

/**
 * 在线图片的磁盘缓存与离线章节存储。
 * 目录结构：`<root>/book_<id>/images/<sha256(url)>.img`、`<root>/book_<id>/chapters/<hash>.json`、
 * `<root>/book_<id>/detail.json`（章节列表快照）、`<root>/shared/`（封面等跨书共享缓存）。
 */
class OnlinePageCache(
    private val rootDir: File,
    private val fetcher: HttpFetcher,
    private val maxAttempts: Int = 3,
    private val retryDelayMs: Long = 300,
) {
    fun bookDir(bookId: Long): File = File(rootDir, "book_$bookId")

    fun imageFile(bookId: Long, url: String): File = File(File(bookDir(bookId), "images"), sha256Hex(url) + ".img")

    fun sharedImageFile(url: String): File = File(File(rootDir, "shared"), sha256Hex(url) + ".img")

    fun isImageCached(bookId: Long, url: String): Boolean = runCatching {
        imageFile(bookId, url).let { it.isFile && it.length() > 0L }
    }.getOrDefault(false)

    /** 读取单页图片：优先命中本书缓存，否则走网络（带重试）并写入缓存。 */
    suspend fun loadImage(bookId: Long, image: SourceImage): ByteArray {
        val file = imageFile(bookId, image.url)
        readBytesOrNull(file)?.let { return it }
        val bytes = fetchWithRetry(image)
        writeAtomically(file, bytes)
        return bytes
    }

    /** 读取共享缓存图片（如搜索/详情封面）；不访问本书目录。 */
    suspend fun loadSharedImage(image: SourceImage): ByteArray {
        val file = sharedImageFile(image.url)
        readBytesOrNull(file)?.let { return it }
        val bytes = fetchWithRetry(image)
        writeAtomically(file, bytes)
        return bytes
    }

    /**
     * 并行下载整章图片到本书缓存（并发上限 [concurrency]），已缓存的跳过。
     * 返回当前已缓存的页数；有失败时抛出中文异常（已成功的页保留，重试只会补缺）。
     */
    suspend fun downloadImages(
        bookId: Long,
        images: List<SourceImage>,
        concurrency: Int = 4,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Int {
        val total = images.size
        if (total == 0) return 0
        val done = AtomicInteger(0)
        val failed = AtomicInteger(0)
        val lock = Any()
        var lastError: String? = null
        coroutineScope {
            val semaphore = Semaphore(concurrency.coerceAtLeast(1))
            for (image in images) {
                launch {
                    semaphore.withPermit {
                        try {
                            val file = imageFile(bookId, image.url)
                            if (readBytesOrNull(file) == null) {
                                writeAtomically(file, fetchWithRetry(image))
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failed.incrementAndGet()
                            synchronized(lock) { lastError = e.message }
                        }
                        val current = done.incrementAndGet()
                        synchronized(lock) { onProgress(current, total) }
                    }
                }
            }
        }
        if (failed.get() > 0) {
            val cached = done.get() - failed.get()
            val reason = lastError?.takeIf { it.isNotBlank() } ?: "网络请求失败"
            throw SourceRequestException("下载中断：已缓存 $cached/$total 页，可重试继续（$reason）", retryable = true)
        }
        return total
    }

    fun saveChapterManifest(
        bookId: Long,
        chapter: SourceChapter,
        detailUrl: String?,
        images: List<SourceImage>,
        savedAt: Long,
    ) {
        val payload = buildJsonObject {
            put("version", MANIFEST_VERSION)
            put("savedAt", savedAt)
            put("detailUrl", detailUrl?.let { JsonPrimitive(it) } ?: JsonNull)
            putJsonObject("chapter") {
                put("title", chapter.title)
                put("url", chapter.url)
                put("group", chapter.group?.let { JsonPrimitive(it) } ?: JsonNull)
            }
            putJsonArray("images") {
                for (image in images) {
                    add(
                        buildJsonObject {
                            put("url", image.url)
                            putJsonObject("headers") {
                                for ((name, value) in image.headers) put(name, value)
                            }
                        },
                    )
                }
            }
        }
        writeAtomically(manifestFile(bookId, chapter.url), payload.toString().toByteArray(Charsets.UTF_8))
    }

    fun loadChapterManifest(bookId: Long, chapterUrl: String): OfflineChapter? =
        loadChapterManifestByFile(manifestFile(bookId, chapterUrl))

    /** 章节是否已完整离线：清单存在且列出的图片全部已缓存。 */
    fun isChapterOffline(bookId: Long, chapterUrl: String): Boolean {
        val manifest = loadChapterManifest(bookId, chapterUrl) ?: return false
        if (manifest.images.isEmpty()) return false
        return manifest.images.all { isImageCached(bookId, it.url) }
    }

    fun offlineChapterUrls(bookId: Long, chapterUrls: List<String>): Set<String> =
        chapterUrls.filter { isChapterOffline(bookId, it) }.toSet()

    fun listOfflineChapters(bookId: Long): List<OfflineChapter> {
        val dir = File(bookDir(bookId), CHAPTER_DIR)
        val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { file -> loadChapterManifestByFile(file) }.sortedBy { it.savedAt }
    }

    /** 删除某章的离线内容：清单与本章图片文件。 */
    fun removeChapter(bookId: Long, chapterUrl: String) {
        val manifest = loadChapterManifest(bookId, chapterUrl)
        manifest?.images?.forEach { image -> runCatching { imageFile(bookId, image.url).delete() } }
        runCatching { manifestFile(bookId, chapterUrl).delete() }
    }

    fun saveChaptersSnapshot(bookId: Long, detail: SourceComicDetail, savedAt: Long) {
        val payload = buildJsonObject {
            put("version", SNAPSHOT_VERSION)
            put("savedAt", savedAt)
            put("title", detail.title)
            put("author", detail.author?.let { JsonPrimitive(it) } ?: JsonNull)
            put("coverUrl", detail.coverUrl?.let { JsonPrimitive(it) } ?: JsonNull)
            put("description", detail.description?.let { JsonPrimitive(it) } ?: JsonNull)
            putJsonArray("tags") {
                for (tag in detail.tags) add(JsonPrimitive(tag))
            }
            putJsonArray("chapters") {
                for (chapter in detail.chapters) {
                    add(
                        buildJsonObject {
                            put("title", chapter.title)
                            put("url", chapter.url)
                            put("group", chapter.group?.let { JsonPrimitive(it) } ?: JsonNull)
                        },
                    )
                }
            }
        }
        writeAtomically(snapshotFile(bookId), payload.toString().toByteArray(Charsets.UTF_8))
    }

    fun loadChaptersSnapshot(bookId: Long): SourceComicDetail? {
        val text = readTextOrNull(snapshotFile(bookId)) ?: return null
        return runCatching {
            val obj = Json.parseToJsonElement(text).jsonObject
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return null
            val chapters = (obj["chapters"] as? JsonArray).orEmpty().mapNotNull { element ->
                val item = element as? JsonObject ?: return@mapNotNull null
                val url = item["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                SourceChapter(
                    title = item["title"]?.jsonPrimitive?.contentOrNull ?: url,
                    url = url,
                    group = item["group"]?.jsonPrimitive?.contentOrNull,
                )
            }
            SourceComicDetail(
                title = title,
                author = obj["author"]?.jsonPrimitive?.contentOrNull,
                coverUrl = obj["coverUrl"]?.jsonPrimitive?.contentOrNull,
                description = obj["description"]?.jsonPrimitive?.contentOrNull,
                tags = (obj["tags"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
                chapters = chapters,
            )
        }.getOrNull()
    }

    /** 删除某本书的全部缓存（在线漫画从书架移除时调用）。 */
    fun deleteBook(bookId: Long) {
        runCatching { bookDir(bookId).deleteRecursively() }
    }

    private fun manifestFile(bookId: Long, chapterUrl: String): File =
        File(File(bookDir(bookId), CHAPTER_DIR), "chapter_${sha256Hex(chapterUrl).take(24)}.json")

    private fun snapshotFile(bookId: Long): File = File(bookDir(bookId), "detail.json")

    private fun loadChapterManifestByFile(file: File): OfflineChapter? {
        val text = readTextOrNull(file) ?: return null
        return runCatching {
            val obj = Json.parseToJsonElement(text).jsonObject
            val chapterObj = obj["chapter"]?.jsonObject ?: return null
            val url = chapterObj["url"]?.jsonPrimitive?.contentOrNull ?: return null
            val images = (obj["images"] as? JsonArray).orEmpty().mapNotNull { element ->
                val item = element as? JsonObject ?: return@mapNotNull null
                val imageUrl = item["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val headers = (item["headers"] as? JsonObject).orEmpty().mapNotNull { (name, value) ->
                    val content = (value as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    name to content
                }.toMap()
                SourceImage(url = imageUrl, headers = headers)
            }
            OfflineChapter(
                chapter = SourceChapter(
                    title = chapterObj["title"]?.jsonPrimitive?.contentOrNull ?: url,
                    url = url,
                    group = chapterObj["group"]?.jsonPrimitive?.contentOrNull,
                ),
                detailUrl = obj["detailUrl"]?.jsonPrimitive?.contentOrNull,
                images = images,
                savedAt = obj["savedAt"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        }.getOrNull()
    }

    private suspend fun fetchWithRetry(image: SourceImage): ByteArray {
        val attempts = maxAttempts.coerceAtLeast(1)
        var last: SourceRequestException? = null
        for (attempt in 1..attempts) {
            try {
                val response = fetcher.execute(HttpRequest(url = image.url, headers = image.headers))
                if (response.code in 200..299) {
                    if (response.body.isNotEmpty()) return response.body
                    last = SourceRequestException("服务器返回了空图片", retryable = true)
                } else {
                    val error = SourceRequestException(
                        message = HttpStatusMessages.message(response.code),
                        retryable = HttpStatusMessages.isRetryable(response.code),
                    )
                    if (!error.retryable) throw error
                    last = error
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SourceRequestException) {
                if (!e.retryable) throw e
                last = e
            } catch (e: HttpNetworkException) {
                last = SourceRequestException(e.message ?: "网络请求失败", retryable = true, cause = e)
            } catch (e: IOException) {
                last = SourceRequestException("网络请求失败：${e.message ?: "未知错误"}", retryable = true, cause = e)
            }
            if (attempt < attempts) delay(retryDelayMs * attempt)
        }
        throw last ?: SourceRequestException("图片加载失败")
    }

    private fun readBytesOrNull(file: File): ByteArray? = runCatching {
        if (!file.isFile || file.length() <= 0L) null else file.readBytes()
    }.getOrNull()

    private fun readTextOrNull(file: File): String? = runCatching {
        if (!file.isFile) null else file.readText(Charsets.UTF_8)
    }.getOrNull()

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val dir = target.parentFile ?: return
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) return
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }

    companion object {
        private const val MANIFEST_VERSION = 1
        private const val SNAPSHOT_VERSION = 1
        private const val CHAPTER_DIR = "chapters"
    }
}
