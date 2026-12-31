package com.zenkit.comics.domain.source

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourceEngineTest {
    private class FakeFetcher(private val handler: (HttpRequest) -> HttpResponse) : HttpFetcher {
        val requests = ArrayList<HttpRequest>()

        override suspend fun execute(request: HttpRequest): HttpResponse {
            requests += request
            return handler(request)
        }
    }

    private fun htmlResponse(html: String, url: String = ""): HttpResponse =
        HttpResponse(code = 200, body = html.toByteArray(Charsets.UTF_8), contentType = "text/html", finalUrl = url)

    private val defaultSearch = """
        { "url": "{base}/s?q={keyword}&p={page}", "items": { "regex": "<a href=\"([^\"]+)\">([^<]+)</a>", "url": 1, "title": 2 } }
    """.trimIndent()

    private val defaultChapters = """
        { "list": { "regex": "<li><a href=\"([^\"]+)\">([^<]+)</a></li>", "url": 1, "title": 2 } }
    """.trimIndent()

    private val defaultPages = """
        { "images": "<img src=\"([^\"]+)\">" }
    """.trimIndent()

    private fun rule(
        search: String = defaultSearch,
        detail: String? = null,
        chapters: String = defaultChapters,
        pages: String = defaultPages,
        extraTop: String = "",
        referer: String = "\"{base}/\"",
        headers: String = "{ \"X-A\": \"1\" }",
        baseUrl: String = "\"baseUrl\": \"https://example.org\",",
    ): SourceRule {
        val json = """
            {
              "format": 1,
              "id": "test.engine",
              "name": "引擎测试",
              $baseUrl
              "referer": $referer,
              "headers": $headers,
              "search": $search,
              "detail": ${detail ?: "{}"},
              "chapters": $chapters,
              "pages": $pages
              $extraTop
            }
        """.trimIndent()
        return SourceRuleParser.parseOrNull(json)
            ?: error("测试规则无效：" + (SourceRuleParser.parse(json) as SourceParseResult.Invalid).errors)
    }

    @Test
    fun `search encodes keyword fills page and sends headers and referer`() = runBlocking {
        val fetcher = FakeFetcher { request ->
            htmlResponse(
                """
                    <a href="/comic/1">海贼王</a>
                    <a href="/comic/1">重复条目</a>
                    <a href="/comic/2">火影忍者</a>
                    <a href="/comic/3">死神</a>
                """.trimIndent(),
                request.url,
            )
        }
        val engine = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
        val limitedSearch = """
            { "url": "{base}/s?q={keyword}&p={page}", "maxResults": 2, "items": { "regex": "<a href=\"([^\"]+)\">([^<]+)</a>", "url": 1, "title": 2 } }
        """.trimIndent()
        val items = engine.search(rule(search = limitedSearch), "one piece", page = 2)

        assertEquals(1, fetcher.requests.size)
        val request = fetcher.requests[0]
        assertEquals("https://example.org/s?q=one%20piece&p=2", request.url)
        assertEquals("GET", request.method)
        assertEquals("1", SourceTemplates.headerValue(request.headers, "X-A"))
        assertEquals("https://example.org/", SourceTemplates.headerValue(request.headers, "Referer"))
        assertEquals(2, items.size)
        assertEquals("海贼王", items[0].title)
        assertEquals("https://example.org/comic/1", items[0].url)
        assertEquals("火影忍者", items[1].title)
        assertEquals("https://example.org/comic/2", items[1].url)
    }

    @Test
    fun `search POST sends filled body and section headers override rule headers`() = runBlocking {
        val fetcher = FakeFetcher { htmlResponse("<a href=\"/comic/1\">A</a>") }
        val search = """
            {
              "url": "{base}/api/search",
              "method": "POST",
              "body": "q={keyword}&p={page}",
              "headers": { "X-A": "section", "Content-Type": "application/x-www-form-urlencoded" },
              "items": { "regex": "<a href=\"([^\"]+)\">([^<]+)</a>", "url": 1, "title": 2 }
            }
        """.trimIndent()
        val engine = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
        val items = engine.search(rule(search = search), "a b", page = 3)

        assertEquals(1, items.size)
        val request = fetcher.requests[0]
        assertEquals("POST", request.method)
        assertEquals("https://example.org/api/search", request.url)
        assertEquals("q=a%20b&p=3", request.body)
        assertEquals("section", SourceTemplates.headerValue(request.headers, "X-A"))
        assertEquals("application/x-www-form-urlencoded", SourceTemplates.headerValue(request.headers, "Content-Type"))
    }

    @Test
    fun `blank keyword returns empty without request`() = runBlocking {
        val fetcher = FakeFetcher { htmlResponse("") }
        val engine = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
        assertEquals(emptyList(), engine.search(rule(), "   "))
        assertTrue(fetcher.requests.isEmpty())
    }

    @Test
    fun `http 404 fails without retry`() = runBlocking {
        val fetcher = FakeFetcher { HttpResponse(404, ByteArray(0)) }
        val engine = SourceEngine(fetcher, maxAttempts = 3, retryDelayMs = 0)
        val error = assertFailsWith<SourceRequestException> { engine.search(rule(), "x") }
        assertTrue(error.message.orEmpty().contains("HTTP 404"))
        assertFalse(error.retryable)
        assertEquals(1, fetcher.requests.size)
    }

    @Test
    fun `server errors are retried and then succeed or surface chinese message`() = runBlocking {
        var calls = 0
        val flaky = FakeFetcher {
            calls++
            if (calls == 1) HttpResponse(503, ByteArray(0)) else htmlResponse("<a href=\"/c/1\">A</a>")
        }
        val engine = SourceEngine(flaky, maxAttempts = 2, retryDelayMs = 0)
        val items = engine.search(rule(), "x")
        assertEquals(1, items.size)
        assertEquals(2, flaky.requests.size)

        val failing = FakeFetcher { HttpResponse(429, ByteArray(0)) }
        val error = assertFailsWith<SourceRequestException> {
            SourceEngine(failing, maxAttempts = 3, retryDelayMs = 0).search(rule(), "x")
        }
        assertTrue(error.message.orEmpty().contains("HTTP 429"))
        assertTrue(error.retryable)
        assertEquals(3, failing.requests.size)
    }

    @Test
    fun `network exceptions are retried and keep chinese message`() = runBlocking {
        val fetcher = FakeFetcher { throw HttpNetworkException("请求超时，请检查网络后重试") }
        val engine = SourceEngine(fetcher, maxAttempts = 2, retryDelayMs = 0)
        val error = assertFailsWith<SourceRequestException> { engine.search(rule(), "x") }
        assertEquals("请求超时，请检查网络后重试", error.message)
        assertTrue(error.retryable)
        assertEquals(2, fetcher.requests.size)
    }

    @Test
    fun `charset option decodes non utf8 pages`() = runBlocking {
        val title = "海贼王"
        val fetcher = FakeFetcher {
            HttpResponse(
                code = 200,
                body = "<a href=\"/c/1\">$title</a>".toByteArray(charset("GBK")),
                contentType = "text/html; charset=GBK",
            )
        }
        val engine = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
        val items = engine.search(rule(extraTop = ",\n\"charset\": \"GBK\""), "x")
        assertEquals(title, items[0].title)
    }

    @Test
    fun `detail extracts metadata chapters and resolves relative urls`() = runBlocking {
        val detail = """
            {
              "titleRegex": "<h1>([^<]+)</h1>",
              "authorRegex": "作者：([^<]+)",
              "coverRegex": "<img class=\"cover\" src=\"([^\"]+)\"",
              "descriptionRegex": "<div class=\"desc\">([\\s\\S]*?)</div>",
              "tagsRegex": "<span class=\"tag\">([^<]+)</span>"
            }
        """.trimIndent()
        val chapters = """
            { "list": { "regex": "<li data-g=\"([^\"]+)\"><a href=\"([^\"]+)\">([^<]+)</a></li>", "url": 2, "title": 3, "group": 1, "reverse": true } }
        """.trimIndent()
        val fetcher = FakeFetcher {
            htmlResponse(
                """
                    <h1>海贼王</h1>
                    <p>作者：尾田荣一郎</p>
                    <img class="cover" src="/cover/1.jpg">
                    <div class="desc">简介<br>第二行 &amp; 更多</div>
                    <span class="tag">热血</span><span class="tag">冒险</span><span class="tag">热血</span>
                    <li data-g="正篇"><a href="ch/1">第一话</a></li>
                    <li data-g="正篇"><a href="ch/2">第二话</a></li>
                """.trimIndent(),
                "https://example.org/comic/1",
            )
        }
        val engine = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
        val result = engine.detail(rule(detail = detail, chapters = chapters), "https://example.org/comic/1")

        assertEquals("https://example.org/comic/1", fetcher.requests[0].url)
        assertEquals("https://example.org/", SourceTemplates.headerValue(fetcher.requests[0].headers, "Referer"))
        assertEquals("海贼王", result.title)
        assertEquals("尾田荣一郎", result.author)
        assertEquals("https://example.org/cover/1.jpg", result.coverUrl)
        assertEquals("简介\n第二行 & 更多", result.description)
        assertEquals(listOf("热血", "冒险"), result.tags)
        assertEquals(2, result.chapters.size)
        assertEquals("第二话", result.chapters[0].title)
        assertEquals("https://example.org/comic/ch/2", result.chapters[0].url)
        assertEquals("正篇", result.chapters[0].group)
        assertEquals("第一话", result.chapters[1].title)
    }

    @Test
    fun `detail falls back when regexes are missing`() = runBlocking {
        val fetcher = FakeFetcher { htmlResponse("<div>nothing</div>", "https://example.org/comic/9") }
        val engine = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
        val result = engine.detail(
            rule(),
            url = "https://example.org/comic/9",
            fallbackTitle = "备用标题",
            fallbackAuthor = "备用作者",
            fallbackCover = "https://img.example.org/c.jpg",
        )
        assertEquals("备用标题", result.title)
        assertEquals("备用作者", result.author)
        assertEquals("https://img.example.org/c.jpg", result.coverUrl)
        assertNull(result.description)
        assertTrue(result.tags.isEmpty())
        assertTrue(result.chapters.isEmpty())
    }

    @Test
    fun `pages uses template pagination url template split and image headers`() = runBlocking {
        val pages = """
            {
              "images": "<img data-src=\"([^\"]+)\">",
              "urlTemplate": "{base}{value}",
              "split": "[,|]",
              "downloadHeaders": { "Accept": "image/*", "Referer": "{detailUrl}" },
              "downloadReferer": "chapter",
              "pagination": { "url": "{base}/chapter/{page}", "maxPages": 3 },
              "maxImages": 5
            }
        """.trimIndent()
        val fetcher = FakeFetcher { request ->
            val html = when (request.url) {
                "https://example.org/chapter/1" -> "<img data-src=\"/img/1.jpg,/img/2.jpg\">"
                "https://example.org/chapter/2" -> "<img data-src=\"/img/2.jpg|/img/3.jpg\">"
                else -> "<img data-src=\"/img/4.jpg\"><img data-src=\"/img/5.jpg\">"
            }
            htmlResponse(html, request.url)
        }
        val engine = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
        val images = engine.pages(
            rule(pages = pages),
            chapterUrl = "https://example.org/chapter/1",
            detailUrl = "https://example.org/comic/1",
        )

        assertEquals(
            listOf(
                "https://example.org/img/1.jpg",
                "https://example.org/img/2.jpg",
                "https://example.org/img/3.jpg",
                "https://example.org/img/4.jpg",
                "https://example.org/img/5.jpg",
            ),
            images.map { it.url },
        )
        assertEquals(
            listOf(
                "https://example.org/chapter/1",
                "https://example.org/chapter/2",
                "https://example.org/chapter/3",
            ),
            fetcher.requests.map { it.url },
        )
        val headers = images[0].headers
        assertEquals("image/*", SourceTemplates.headerValue(headers, "Accept"))
        assertEquals("https://example.org/comic/1", SourceTemplates.headerValue(headers, "Referer"))
        assertEquals("1", SourceTemplates.headerValue(headers, "X-A"))
    }

    @Test
    fun `pages follows next links prevents loops and respects maxImages`() = runBlocking {
        val pages = """
            {
              "images": "<img src=\"([^\"]+)\">",
              "pagination": { "nextRegex": "<a class=\"next\" href=\"([^\"]+)\">下一页</a>", "maxPages": 5 },
              "maxImages": 2
            }
        """.trimIndent()
        val fetcher = FakeFetcher { request ->
            val html = when (request.url) {
                "https://example.org/ch/1" -> "<img src=\"/1.jpg\"><a class=\"next\" href=\"?p=2\">下一页</a>"
                else -> "<img src=\"/2.jpg\"><img src=\"/3.jpg\"><a class=\"next\" href=\"?p=2\">下一页</a>"
            }
            htmlResponse(html, request.url)
        }
        val engine = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
        val images = engine.pages(rule(pages = pages), chapterUrl = "https://example.org/ch/1")
        assertEquals(listOf("https://example.org/1.jpg", "https://example.org/2.jpg"), images.map { it.url })
        assertEquals(
            listOf("https://example.org/ch/1", "https://example.org/ch/1?p=2"),
            fetcher.requests.map { it.url },
        )

        val loopFetcher = FakeFetcher { request ->
            htmlResponse(
                "<img src=\"/1.jpg\"><a class=\"next\" href=\"${request.url}\">下一页</a>",
                request.url,
            )
        }
        val loopImages = SourceEngine(loopFetcher, maxAttempts = 1, retryDelayMs = 0)
            .pages(rule(pages = pages.replace("\"maxImages\": 2", "\"maxImages\": 10")), chapterUrl = "https://example.org/ch/1")
        assertEquals(1, loopImages.size)
        assertEquals(1, loopFetcher.requests.size)
    }

    @Test
    fun `download referer modes detail none and template`() = runBlocking {
        val fetcher = FakeFetcher { htmlResponse("<img src=\"/1.jpg\">", "https://example.org/ch/1") }
        val engine = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
        val basePages = """
            { "images": "<img src=\"([^\"]+)\">", "downloadReferer": "DEFAULT_MODE" }
        """.trimIndent()

        val detailMode = engine.pages(
            rule(pages = basePages.replace("DEFAULT_MODE", "detail")),
            chapterUrl = "https://example.org/ch/1",
            detailUrl = "https://example.org/comic/1",
        )
        assertEquals(
            "https://example.org/comic/1",
            SourceTemplates.headerValue(detailMode[0].headers, "Referer"),
        )

        val noneMode = engine.pages(
            rule(pages = basePages.replace("DEFAULT_MODE", "none")),
            chapterUrl = "https://example.org/ch/1",
            detailUrl = "https://example.org/comic/1",
        )
        assertNull(SourceTemplates.headerValue(noneMode[0].headers, "Referer"))

        val templateMode = engine.pages(
            rule(pages = basePages.replace("DEFAULT_MODE", "{chapterUrl}?from=app")),
            chapterUrl = "https://example.org/ch/1",
            detailUrl = "https://example.org/comic/1",
        )
        assertEquals(
            "https://example.org/ch/1?from=app",
            SourceTemplates.headerValue(templateMode[0].headers, "Referer"),
        )
    }

    @Test
    fun `pages without images returns empty`() = runBlocking {
        val fetcher = FakeFetcher { htmlResponse("<p>没有图片</p>", "https://example.org/ch/1") }
        val images = SourceEngine(fetcher, maxAttempts = 1, retryDelayMs = 0)
            .pages(rule(), chapterUrl = "https://example.org/ch/1")
        assertTrue(images.isEmpty())
    }

    @Test
    fun `coverImage attaches rule headers and referer`() {
        val engine = SourceEngine(FakeFetcher { htmlResponse("") }, maxAttempts = 1, retryDelayMs = 0)
        val image = engine.coverImage(
            rule(),
            detailUrl = "https://example.org/comic/1",
            coverUrl = "https://img.example.org/c.jpg",
        )
        assertEquals("https://img.example.org/c.jpg", image.url)
        assertEquals("https://example.org/", SourceTemplates.headerValue(image.headers, "Referer"))
        assertEquals("1", SourceTemplates.headerValue(image.headers, "X-A"))
    }
}
