package com.zenkit.comics.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourceRuleParserTest {
    private fun minimal(
        id: String = "demo.test",
        baseUrlLine: String = "\"baseUrl\": \"https://example.org\",",
        searchUrl: String = "\"{base}/search?q={keyword}\"",
        extraSearch: String = "",
        extraTop: String = "",
        format: String = "1",
        pagesLine: String = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\"",
    ): String = """
            {
              "format": $format,
              "id": "$id",
              "name": "测试图源",
              $baseUrlLine
              "search": {
                "url": $searchUrl,
                "items": { "regex": "<a href=\"([^\"]+)\">([^<]+)</a>", "url": 1, "title": 2 }
                $extraSearch
              },
              "chapters": { "list": { "regex": "<li><a href=\"([^\"]+)\">([^<]+)</a></li>", "url": 1, "title": 2 } },
              "pages": { $pagesLine }
              $extraTop
            }
    """.trimIndent()

    private fun invalidErrors(text: String): List<String> {
        val result = SourceRuleParser.parse(text)
        assertIs<SourceParseResult.Invalid>(result)
        return result.errors
    }

    @Test
    fun `minimal rule parses with defaults`() {
        val result = SourceRuleParser.parse(minimal())
        assertIs<SourceParseResult.Valid>(result)
        val rule = result.rule
        assertEquals("demo.test", rule.id)
        assertEquals("测试图源", rule.name)
        assertEquals("1.0", rule.version)
        assertEquals("UTF-8", rule.charset)
        assertEquals("https://example.org", rule.baseUrl)
        assertEquals("GET", rule.search.method)
        assertEquals(SourceSearchRule.DEFAULT_MAX_RESULTS, rule.search.maxResults)
        assertEquals(SourceListRule.DEFAULT_LIMIT, rule.search.items.limit)
        assertNull(rule.search.items.coverGroup)
        assertFalse(rule.chapters.reverse)
        assertEquals(REFERER_CHAPTER, rule.pages.downloadReferer)
        assertEquals(SourcePagesRule.DEFAULT_MAX_IMAGES, rule.pages.maxImages)
        assertNull(rule.pages.pagination)
        assertEquals(emptyMap(), rule.pages.downloadHeaders)
    }

    @Test
    fun `demo template is a valid rule`() {
        val result = SourceRuleParser.parse(SourceDemo.TEMPLATE_JSON)
        assertIs<SourceParseResult.Valid>(result)
        assertEquals("demo.example", result.rule.id)
        assertEquals("https://example.org", result.rule.baseUrl)
        assertNotNull(result.rule.pages.pagination)
        assertEquals(3, result.rule.search.items.coverGroup)
    }

    @Test
    fun `empty and malformed json are rejected`() {
        assertTrue(invalidErrors("  ").any { it.contains("为空") })
        assertTrue(invalidErrors("{ not json").any { it.contains("不是有效的 JSON") })
        assertTrue(invalidErrors("[1, 2]").any { it.contains("顶层必须是 JSON 对象") })
    }

    @Test
    fun `oversized json is rejected`() {
        val big = "{ \"pad\": \"" + "x".repeat(SourceRuleParser.MAX_JSON_CHARS + 1) + "\" }"
        assertTrue(invalidErrors(big).any { it.contains("过大") })
    }

    @Test
    fun `format version must match`() {
        val errors = invalidErrors(minimal(format = "2"))
        assertTrue(errors.any { it.contains("format 必须为 1") })
    }

    @Test
    fun `id and name are validated`() {
        assertTrue(invalidErrors(minimal(id = "Bad ID")).any { it.contains("id 需为") })
        assertTrue(invalidErrors(minimal(id = "a")).any { it.contains("id 需为") })
        val longName = "名".repeat(41)
        val text = minimal().replace("\"测试图源\"", "\"$longName\"")
        assertTrue(invalidErrors(text).any { it.contains("name 不能超过") })
    }

    @Test
    fun `unknown fields are reported with path`() {
        val errors = invalidErrors(minimal(extraTop = ",\n\"extra\": 1"))
        assertTrue(errors.any { it.contains("未知字段：extra") })
        val searchErrors = invalidErrors(minimal(extraSearch = ",\n\"foo\": 1"))
        assertTrue(searchErrors.any { it.contains("未知字段：search.foo") })
    }

    @Test
    fun `search url requires keyword placeholder`() {
        val errors = invalidErrors(minimal(searchUrl = "\"{base}/search\""))
        assertTrue(errors.any { it.contains("{keyword}") })
    }

    @Test
    fun `relative url requires baseUrl`() {
        val errors = invalidErrors(minimal(baseUrlLine = "", searchUrl = "\"/search?q={keyword}\""))
        assertTrue(errors.any { it.contains("search.url") && it.contains("baseUrl") })
    }

    @Test
    fun `regex syntax and capture group bounds are validated`() {
        val badRegex = minimal().replace("\"<a href=\\\"([^\\\"]+)\\\">([^<]+)</a>\"", "\"<a href=([\"")
        assertTrue(invalidErrors(badRegex).any { it.contains("search.items.regex 不是有效的正则表达式") })

        val badGroup = minimal().replace("\"url\": 1, \"title\": 2", "\"url\": 1, \"title\": 5")
        val errors = invalidErrors(badGroup)
        assertTrue(errors.any { it.contains("search.items.regex 引用了第 5 个捕获组") })
    }

    @Test
    fun `group numbers must be positive`() {
        val text = minimal().replace("\"url\": 1, \"title\": 2", "\"url\": 0, \"title\": 2")
        assertTrue(invalidErrors(text).any { it.contains("捕获组编号需从 1 开始") })
    }

    @Test
    fun `headers reject injection and invalid names`() {
        val injected = minimal(extraTop = ",\n\"headers\": { \"X-Test\": \"a\\r\\nb\" }")
        assertTrue(invalidErrors(injected).any { it.contains("不能包含换行") })
        val badName = minimal(extraTop = ",\n\"headers\": { \"Bad Name\": \"x\" }")
        assertTrue(invalidErrors(badName).any { it.contains("不是合法的请求头名称") })
        val notString = minimal(extraTop = ",\n\"headers\": { \"X-Num\": 3 }")
        assertTrue(invalidErrors(notString).any { it.contains("必须是字符串") })
        val ok = SourceRuleParser.parse(minimal(extraTop = ",\n\"headers\": { \"X-Ok\": \"1\" }"))
        assertIs<SourceParseResult.Valid>(ok)
        assertEquals("1", ok.rule.headers["X-Ok"])
    }

    @Test
    fun `POST search requires body and accepts templates`() {
        val missingBody = minimal(extraSearch = ",\n\"method\": \"post\"")
        assertTrue(invalidErrors(missingBody).any { it.contains("search.body 不能为空") })
        val ok = SourceRuleParser.parse(
            minimal(extraSearch = ",\n\"method\": \"post\",\n\"body\": \"q={keyword}&page={page}\""),
        )
        assertIs<SourceParseResult.Valid>(ok)
        assertEquals("POST", ok.rule.search.method)
        assertEquals("q={keyword}&page={page}", ok.rule.search.body)
        val badMethod = minimal(extraSearch = ",\n\"method\": \"PUT\"")
        assertTrue(invalidErrors(badMethod).any { it.contains("只支持 GET 或 POST") })
        val keywordOnlyInBody = minimal(
            searchUrl = "\"{base}/api/search\"",
            extraSearch = ",\n\"method\": \"POST\",\n\"body\": \"q={keyword}\"",
        )
        assertIs<SourceParseResult.Valid>(SourceRuleParser.parse(keywordOnlyInBody))
    }

    @Test
    fun `charset must be supported`() {
        val errors = invalidErrors(minimal(extraTop = ",\n\"charset\": \"NOT-A-CHARSET\""))
        assertTrue(errors.any { it.contains("charset 不受支持") })
        val ok = SourceRuleParser.parse(minimal(extraTop = ",\n\"charset\": \"GBK\""))
        assertIs<SourceParseResult.Valid>(ok)
    }

    @Test
    fun `pages split and pagination are validated`() {
        val emptySplit = minimal(
            pagesLine = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\", \"split\": \".*\"",
        )
        assertTrue(invalidErrors(emptySplit).any { it.contains("pages.split 不能匹配空字符串") })

        val badSplit = minimal(
            pagesLine = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\", \"split\": \"[\"",
        )
        assertTrue(invalidErrors(badSplit).any { it.contains("pages.split 不是有效的正则表达式") })

        val both = minimal(
            pagesLine = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\", \"pagination\": { \"url\": \"{base}/p/{page}\", \"nextRegex\": \"next=([^&]+)\" }",
        )
        assertTrue(invalidErrors(both).any { it.contains("只能配置 url 或 nextRegex") })

        val missingPage = minimal(
            pagesLine = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\", \"pagination\": { \"url\": \"{base}/p/\" }",
        )
        assertTrue(invalidErrors(missingPage).any { it.contains("必须包含 {page}") })

        val badMax = minimal(
            pagesLine = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\", \"pagination\": { \"nextRegex\": \"next=(\\\\d+)\", \"maxPages\": 1 }",
        )
        assertTrue(invalidErrors(badMax).any { it.contains("maxPages 需在 2~50") })

        val ok = SourceRuleParser.parse(
            minimal(
                pagesLine = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\", \"pagination\": { \"url\": \"{base}/p/{page}\", \"maxPages\": 5 }",
            ),
        )
        assertIs<SourceParseResult.Valid>(ok)
        assertEquals(5, ok.rule.pages.pagination?.maxPages)
    }

    @Test
    fun `download referer accepts modes templates and urls`() {
        val okTemplate = SourceRuleParser.parse(
            minimal(
                pagesLine = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\", \"downloadReferer\": \"{detailUrl}\"",
            ),
        )
        assertIs<SourceParseResult.Valid>(okTemplate)
        assertEquals("{detailUrl}", okTemplate.rule.pages.downloadReferer)

        val okUrl = SourceRuleParser.parse(
            minimal(
                pagesLine = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\", \"downloadReferer\": \"https://example.org/ref\"",
            ),
        )
        assertIs<SourceParseResult.Valid>(okUrl)

        val bad = minimal(
            pagesLine = "\"images\": \"<img src=\\\"([^\\\"]+)\\\">\", \"downloadReferer\": \"whatever\"",
        )
        assertTrue(invalidErrors(bad).any { it.contains("downloadReferer") })
    }

    @Test
    fun `top level optional fields are parsed`() {
        val text = minimal(
            extraTop = """,
                "version": "2.1",
                "description": "说明",
                "referer": "{base}/",
                "headers": { "X-A": "1" }
            """.trimIndent(),
        )
        val result = SourceRuleParser.parse(text)
        assertIs<SourceParseResult.Valid>(result)
        assertEquals("2.1", result.rule.version)
        assertEquals("说明", result.rule.description)
        assertEquals("{base}/", result.rule.referer)
        assertEquals(mapOf("X-A" to "1"), result.rule.headers)
    }

    @Test
    fun `invalid referer is rejected`() {
        val text = minimal(extraTop = ",\n\"referer\": \"/relative\"")
        assertTrue(invalidErrors(text).any { it.contains("referer") })
    }

    @Test
    fun `detail section is optional and validates regex`() {
        val ok = SourceRuleParser.parse(minimal())
        assertIs<SourceParseResult.Valid>(ok)
        assertNull(ok.rule.detail.titleRegex)

        val withDetail = SourceRuleParser.parse(
            minimal(extraTop = ",\n\"detail\": { \"titleRegex\": \"<h1>([^<]+)</h1>\", \"tagsRegex\": \"<span class=\\\"t\\\">([^<]+)</span>\" }"),
        )
        assertIs<SourceParseResult.Valid>(withDetail)
        assertEquals("<h1>([^<]+)</h1>", withDetail.rule.detail.titleRegex)

        val badDetail = minimal(extraTop = ",\n\"detail\": { \"titleRegex\": \"([\" }")
        assertTrue(invalidErrors(badDetail).any { it.contains("detail.titleRegex") })

        val detailWrongType = minimal(extraTop = ",\n\"detail\": []")
        assertTrue(invalidErrors(detailWrongType).any { it.contains("detail 必须是 JSON 对象") })
    }

    @Test
    fun `chapters list supports reverse group and url template`() {
        val text = minimal().replace(
            "\"chapters\": { \"list\": { \"regex\": \"<li><a href=\\\"([^\\\"]+)\\\">([^<]+)</a></li>\", \"url\": 1, \"title\": 2 } }",
            "\"chapters\": { \"list\": { \"regex\": \"<li data-g=\\\"([^\\\"]+)\\\"><a href=\\\"([^\\\"]+)\\\">([^<]+)</a></li>\", \"url\": 2, \"title\": 3, \"group\": 1, \"reverse\": true, \"urlTemplate\": \"{base}/read/{value}\" } }",
        )
        val result = SourceRuleParser.parse(text)
        assertIs<SourceParseResult.Valid>(result)
        val list = result.rule.chapters
        assertTrue(list.reverse)
        assertEquals(1, list.groupGroup)
        assertEquals("{base}/read/{value}", list.urlTemplate)
    }

    @Test
    fun `multiple errors are collected together`() {
        val text = minimal(id = "Bad ID", format = "9")
        val errors = invalidErrors(text)
        assertTrue(errors.size >= 2)
        assertTrue(errors.any { it.contains("id 需为") })
        assertTrue(errors.any { it.contains("format 必须为 1") })
    }

    @Test
    fun `parseOrNull returns null for invalid input`() {
        assertNull(SourceRuleParser.parseOrNull("{}"))
        assertNotNull(SourceRuleParser.parseOrNull(minimal()))
    }
}
