package com.zenkit.comics.data.online

import com.zenkit.comics.domain.source.HttpFetcher
import com.zenkit.comics.domain.source.HttpNetworkException
import com.zenkit.comics.domain.source.HttpRequest
import com.zenkit.comics.domain.source.HttpResponse
import com.zenkit.comics.domain.source.SourceChapter
import com.zenkit.comics.domain.source.SourceComicDetail
import com.zenkit.comics.domain.source.SourceImage
import com.zenkit.comics.domain.source.SourceRequestException
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnlinePageCacheTest {
    private class FakeFetcher(private val handler: (HttpRequest) -> HttpResponse) : HttpFetcher {
        val requests = CopyOnWriteArrayList<HttpRequest>()

        override suspend fun execute(request: HttpRequest): HttpResponse {
            requests += request
            return handler(request)
        }
    }

    private suspend fun withTempDir(block: suspend (File) -> Unit) {
        val dir = Files.createTempDirectory("online-cache-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun ok(bytes: ByteArray): HttpResponse = HttpResponse(code = 200, body = bytes)

    @Test
    fun `loadImage caches bytes on disk and skips network when cached`() = runBlocking {
        withTempDir { dir ->
            val fetcher = FakeFetcher { ok("img-1".toByteArray()) }
            val cache = OnlinePageCache(dir, fetcher, maxAttempts = 3, retryDelayMs = 0)
            val image = SourceImage(url = "https://example.org/a.jpg", headers = mapOf("Referer" to "https://example.org/"))

            val first = cache.loadImage(1L, image)
            val second = cache.loadImage(1L, image)

            assertContentEquals("img-1".toByteArray(), first)
            assertContentEquals(first, second)
            assertEquals(1, fetcher.requests.size)
            assertEquals("https://example.org/", fetcher.requests[0].headers["Referer"])
            assertTrue(cache.isImageCached(1L, image.url))
            assertFalse(cache.isImageCached(2L, image.url))
            assertTrue(cache.imageFile(1L, image.url).let { it.isFile && it.name.endsWith(".img") })
        }
    }

    @Test
    fun `loadImage retries server errors and gives up on 404`() = runBlocking {
        withTempDir { dir ->
            var calls = 0
            val flaky = FakeFetcher {
                calls++
                if (calls < 3) HttpResponse(503, ByteArray(0)) else ok("ok".toByteArray())
            }
            val cache = OnlinePageCache(dir, flaky, maxAttempts = 3, retryDelayMs = 0)
            assertContentEquals("ok".toByteArray(), cache.loadImage(1L, SourceImage("https://example.org/a.jpg")))
            assertEquals(3, flaky.requests.size)

            val missing = FakeFetcher { HttpResponse(404, ByteArray(0)) }
            val cache2 = OnlinePageCache(dir, missing, maxAttempts = 3, retryDelayMs = 0)
            val error = assertFailsWith<SourceRequestException> {
                cache2.loadImage(1L, SourceImage("https://example.org/missing.jpg"))
            }
            assertTrue(error.message.orEmpty().contains("HTTP 404"))
            assertEquals(1, missing.requests.size)
        }
    }

    @Test
    fun `loadImage retries network errors and empty body`() = runBlocking {
        withTempDir { dir ->
            var calls = 0
            val fetcher = FakeFetcher {
                calls++
                when (calls) {
                    1 -> throw HttpNetworkException("请求超时，请检查网络后重试")
                    2 -> ok(ByteArray(0))
                    else -> ok("done".toByteArray())
                }
            }
            val cache = OnlinePageCache(dir, fetcher, maxAttempts = 3, retryDelayMs = 0)
            assertContentEquals("done".toByteArray(), cache.loadImage(1L, SourceImage("https://example.org/x.jpg")))
            assertEquals(3, fetcher.requests.size)
        }
    }

    @Test
    fun `shared image cache is reused across books`() = runBlocking {
        withTempDir { dir ->
            val fetcher = FakeFetcher { ok("cover".toByteArray()) }
            val cache = OnlinePageCache(dir, fetcher, maxAttempts = 1, retryDelayMs = 0)
            val image = SourceImage("https://example.org/cover.jpg")
            assertContentEquals("cover".toByteArray(), cache.loadSharedImage(image))
            assertContentEquals("cover".toByteArray(), cache.loadSharedImage(image))
            assertEquals(1, fetcher.requests.size)
            assertTrue(cache.sharedImageFile(image.url).isFile)
        }
    }

    @Test
    fun `downloadImages caches all pages reports progress and skips cached`() = runBlocking {
        withTempDir { dir ->
            val fetcher = FakeFetcher { request -> ok(request.url.toByteArray()) }
            val cache = OnlinePageCache(dir, fetcher, maxAttempts = 1, retryDelayMs = 0)
            val images = (1..5).map { SourceImage("https://example.org/p$it.jpg") }
            val progress = ArrayList<Pair<Int, Int>>()

            val count = cache.downloadImages(7L, images, concurrency = 3) { done, total -> progress += done to total }

            assertEquals(5, count)
            assertEquals(5, fetcher.requests.size)
            assertEquals(5, progress.last().first)
            assertTrue(progress.all { it.second == 5 })
            assertTrue(images.all { cache.isImageCached(7L, it.url) })

            val again = cache.downloadImages(7L, images, concurrency = 3)
            assertEquals(5, again)
            assertEquals(5, fetcher.requests.size)
        }
    }

    @Test
    fun `downloadImages reports partial failure and retry only fetches missing pages`() = runBlocking {
        withTempDir { dir ->
            val first = FakeFetcher { request ->
                if (request.url.endsWith("p2.jpg")) HttpResponse(404, ByteArray(0)) else ok("x".toByteArray())
            }
            val cache = OnlinePageCache(dir, first, maxAttempts = 1, retryDelayMs = 0)
            val images = (1..3).map { SourceImage("https://example.org/p$it.jpg") }
            val error = assertFailsWith<SourceRequestException> { cache.downloadImages(3L, images) }
            assertTrue(error.message.orEmpty().contains("下载中断"))
            assertTrue(error.message.orEmpty().contains("2/3"))
            assertTrue(error.retryable)

            val second = FakeFetcher { ok("y".toByteArray()) }
            val retryCache = OnlinePageCache(dir, second, maxAttempts = 1, retryDelayMs = 0)
            assertEquals(3, retryCache.downloadImages(3L, images))
            assertEquals(listOf("https://example.org/p2.jpg"), second.requests.map { it.url })
        }
    }

    @Test
    fun `chapter manifest roundtrip and offline detection`() = runBlocking {
        withTempDir { dir ->
            val fetcher = FakeFetcher { ok("data".toByteArray()) }
            val cache = OnlinePageCache(dir, fetcher, maxAttempts = 1, retryDelayMs = 0)
            val chapter = SourceChapter(title = "第一话", url = "https://example.org/ch/1", group = "正篇")
            val images = listOf(
                SourceImage("https://example.org/1.jpg", mapOf("Referer" to "https://example.org/ch/1")),
                SourceImage("https://example.org/2.jpg"),
            )

            assertNull(cache.loadChapterManifest(10L, chapter.url))
            assertFalse(cache.isChapterOffline(10L, chapter.url))

            cache.saveChapterManifest(10L, chapter, "https://example.org/comic/1", images, savedAt = 1234L)
            val loaded = cache.loadChapterManifest(10L, chapter.url)
            assertNotNull(loaded)
            assertEquals(chapter, loaded.chapter)
            assertEquals("https://example.org/comic/1", loaded.detailUrl)
            assertEquals(1234L, loaded.savedAt)
            assertEquals(images, loaded.images)
            // 清单存在但图片尚未缓存，不算离线
            assertFalse(cache.isChapterOffline(10L, chapter.url))

            images.forEach { cache.loadImage(10L, it) }
            assertTrue(cache.isChapterOffline(10L, chapter.url))
            assertEquals(setOf(chapter.url), cache.offlineChapterUrls(10L, listOf(chapter.url, "https://example.org/ch/2")))
            assertEquals(listOf("第一话"), cache.listOfflineChapters(10L).map { it.chapter.title })

            cache.removeChapter(10L, chapter.url)
            assertNull(cache.loadChapterManifest(10L, chapter.url))
            assertFalse(cache.isImageCached(10L, images[0].url))
            assertTrue(cache.listOfflineChapters(10L).isEmpty())
        }
    }

    @Test
    fun `corrupt manifest and snapshot return null instead of throwing`() = runBlocking {
        withTempDir { dir ->
            val cache = OnlinePageCache(dir, FakeFetcher { ok(ByteArray(0)) }, maxAttempts = 1, retryDelayMs = 0)
            val chapterUrl = "https://example.org/ch/1"
            val digest = MessageDigest.getInstance("SHA-256").digest(chapterUrl.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val manifest = File(File(cache.bookDir(5L), "chapters").also { it.mkdirs() }, "chapter_${digest.take(24)}.json")
            manifest.writeText("{ not json")
            assertNull(cache.loadChapterManifest(5L, chapterUrl))
            assertFalse(cache.isChapterOffline(5L, chapterUrl))
            assertTrue(cache.listOfflineChapters(5L).isEmpty())

            File(cache.bookDir(5L), "detail.json").writeText("[1,2,3]")
            assertNull(cache.loadChaptersSnapshot(5L))
        }
    }

    @Test
    fun `chapters snapshot roundtrip and deleteBook removes files`() = runBlocking {
        withTempDir { dir ->
            val cache = OnlinePageCache(dir, FakeFetcher { ok("x".toByteArray()) }, maxAttempts = 1, retryDelayMs = 0)
            val detail = SourceComicDetail(
                title = "海贼王",
                author = "尾田荣一郎",
                coverUrl = "https://example.org/c.jpg",
                description = "简介",
                tags = listOf("热血", "冒险"),
                chapters = listOf(
                    SourceChapter("第一话", "https://example.org/ch/1", "正篇"),
                    SourceChapter("第二话", "https://example.org/ch/2", null),
                ),
            )
            cache.saveChaptersSnapshot(8L, detail, savedAt = 99L)
            val loaded = cache.loadChaptersSnapshot(8L)
            assertEquals(detail, loaded)

            cache.saveChapterManifest(8L, detail.chapters[0], detail.chapters[0].url, emptyList(), savedAt = 1L)
            cache.deleteBook(8L)
            assertNull(cache.loadChaptersSnapshot(8L))
            assertNull(cache.loadChapterManifest(8L, detail.chapters[0].url))
            assertFalse(cache.bookDir(8L).exists())
        }
    }
}
