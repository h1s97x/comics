package com.zenkit.comics.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourceExtractorTest {
    private fun listRule(
        regex: String = "<a href=\"([^\"]+)\" data-cover=\"([^\"]+)\">([^<]+)</a>",
        urlGroup: Int = 1,
        titleGroup: Int = 3,
        coverGroup: Int? = 2,
        authorGroup: Int? = null,
        groupGroup: Int? = null,
        reverse: Boolean = false,
        urlTemplate: String? = null,
        limit: Int = 500,
    ) = SourceListRule(regex, urlGroup, titleGroup, coverGroup, authorGroup, groupGroup, reverse, urlTemplate, limit)

    private fun pagesRule(
        imagesRegex: String = "<img data-src=\"([^\"]+)\">",
        urlTemplate: String? = null,
        splitSeparator: String? = null,
        maxImages: Int = 300,
    ) = SourcePagesRule(imagesRegex, urlTemplate, splitSeparator, emptyMap(), REFERER_CHAPTER, null, maxImages)

    @Test
    fun `extractList resolves urls covers and decodes entities`() {
        val html = """
            <a href="/comic/1" data-cover="/c/1.jpg">海贼王 &amp; 路飞</a>
            <a href="https://cdn.example.org/comic/2" data-cover="//img.example.org/2.jpg">第二本</a>
        """.trimIndent()
        val entries = SourceExtractor.extractList(listRule(), html, "https://example.org/list")
        assertEquals(2, entries.size)
        assertEquals("https://example.org/comic/1", entries[0].url)
        assertEquals("海贼王 & 路飞", entries[0].title)
        assertEquals("https://example.org/c/1.jpg", entries[0].cover)
        assertEquals("https://cdn.example.org/comic/2", entries[1].url)
        assertEquals("https://img.example.org/2.jpg", entries[1].cover)
    }

    @Test
    fun `extractList supports author group url template reverse and limit`() {
        val html = """
            <a href="ch/1" data-cover="" data-author="甲">第一章</a>
            <a href="ch/2" data-cover="" data-author="乙">第二章</a>
            <a href="ch/3" data-cover="" data-author="丙">第三章</a>
        """.trimIndent()
        val rule = listRule(
            regex = "<a href=\"([^\"]+)\" data-cover=\"([^\"]*)\" data-author=\"([^\"]+)\">([^<]+)</a>",
            urlGroup = 1,
            titleGroup = 4,
            coverGroup = 2,
            authorGroup = 3,
            reverse = true,
            urlTemplate = "{base}/read/{value}",
            limit = 2,
        )
        val entries = SourceExtractor.extractList(rule, html, "https://example.org")
        assertEquals(2, entries.size)
        // 先取前 2 条再反序
        assertEquals("https://example.org/read/ch/2", entries[0].url)
        assertEquals("第二章", entries[0].title)
        assertEquals("乙", entries[0].author)
        assertNull(entries[0].cover)
        assertEquals("https://example.org/read/ch/1", entries[1].url)
    }

    @Test
    fun `extractList skips entries with invalid urls and falls back to url as title`() {
        val html = """
            <a href="javascript:void(0)" data-cover="">坏链接</a>
            <a href="/comic/2" data-cover=""></a>
        """.trimIndent()
        val rule = listRule(regex = "<a href=\"([^\"]+)\" data-cover=\"([^\"]*)\">([^<]*)</a>")
        val entries = SourceExtractor.extractList(rule, html, "https://example.org/")
        assertEquals(1, entries.size)
        assertEquals("https://example.org/comic/2", entries[0].url)
        assertEquals("https://example.org/comic/2", entries[0].title)
    }

    @Test
    fun `extractList returns empty for invalid regex`() {
        assertEquals(emptyList(), SourceExtractor.extractList(listRule(regex = "(["), "<a>x</a>", null))
    }

    @Test
    fun `extractFirst uses group one when present otherwise whole match`() {
        assertEquals("标题", SourceExtractor.extractFirst("<h1>([^<]+)</h1>", "<div><h1>标题</h1></div>"))
        assertEquals("abc", SourceExtractor.extractFirst("[a-c]+", "xxabcyy"))
        assertNull(SourceExtractor.extractFirst("<h1>([^<]+)</h1>", "<p>none</p>"))
        assertNull(SourceExtractor.extractFirst(null, "anything"))
    }

    @Test
    fun `extractAll collects distinct values in order`() {
        val html = "<span class=\"tag\">热血</span><span class=\"tag\">冒险</span><span class=\"tag\">热血</span>"
        assertEquals(
            listOf("热血", "冒险"),
            SourceExtractor.extractAll("<span class=\"tag\">([^<]+)</span>", html),
        )
    }

    @Test
    fun `extractImageCandidates splits lazy-load values and applies template`() {
        val html = """
            <img data-src="/img/1.jpg,/img/2.jpg|/img/3.jpg">
            <img data-src="/img/4.jpg">
        """.trimIndent()
        val candidates = SourceExtractor.extractImageCandidates(
            pagesRule(splitSeparator = "[,|]", urlTemplate = "{base}{value}"),
            html,
            "https://example.org",
        )
        assertEquals(
            listOf(
                "https://example.org/img/1.jpg",
                "https://example.org/img/2.jpg",
                "https://example.org/img/3.jpg",
                "https://example.org/img/4.jpg",
            ),
            candidates,
        )
    }

    @Test
    fun `extractImageCandidates respects maxImages and regex without groups`() {
        val html = "<img data-src=\"/a.jpg\"><img data-src=\"/b.jpg\"><img data-src=\"/c.jpg\">"
        assertEquals(
            listOf("/a.jpg", "/b.jpg"),
            SourceExtractor.extractImageCandidates(pagesRule(maxImages = 2), html),
        )
        val noGroup = pagesRule(imagesRegex = "/[a-z]\\.jpg")
        assertEquals(listOf("/a.jpg", "/b.jpg", "/c.jpg"), SourceExtractor.extractImageCandidates(noGroup, html))
    }

    @Test
    fun `plainText strips tags keeps line breaks and unescapes`() {
        val html = "<p>第一段</p><div>第二段&amp;更多<br/>换行&nbsp;空格</div>"
        assertEquals("第一段\n第二段&更多\n换行 空格", SourceExtractor.plainText(html))
    }
}
