package com.zenkit.comics.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourceTemplatesTest {
    @Test
    fun `encodeQuery escapes spaces and chinese`() {
        assertEquals("%E6%B5%B7%E8%B4%BC%E7%8E%8B", SourceTemplates.encodeQuery("海贼王"))
        assertEquals("one%20piece%20a%26b", SourceTemplates.encodeQuery("one piece a&b"))
    }

    @Test
    fun `fill replaces known placeholders and keeps unknown ones`() {
        val filled = SourceTemplates.fill(
            "{base}/s?q={keyword}&p={page}&x={unknown}",
            mapOf("base" to "https://example.org", "keyword" to "a%20b", "page" to "2"),
        )
        assertEquals("https://example.org/s?q=a%20b&p=2&x={unknown}", filled)
        assertEquals("no placeholders", SourceTemplates.fill("no placeholders", mapOf("a" to "b")))
    }

    @Test
    fun `htmlUnescape handles named decimal hex and unknown entities`() {
        assertEquals("Tom & Jerry <b>\"'", SourceTemplates.htmlUnescape("Tom &amp; Jerry &lt;b&gt;&quot;&apos;"))
        assertEquals("A B", SourceTemplates.htmlUnescape("A&nbsp;B"))
        assertEquals("中文", SourceTemplates.htmlUnescape("&#20013;&#x6587;"))
        assertEquals("&unknown;", SourceTemplates.htmlUnescape("&unknown;"))
        assertEquals("plain", SourceTemplates.htmlUnescape("plain"))
    }

    @Test
    fun `resolveUrl resolves absolute relative protocol relative and spaces`() {
        assertEquals(
            "https://cdn.example.org/a.jpg",
            SourceTemplates.resolveUrl("https://example.org", "https://cdn.example.org/a.jpg"),
        )
        assertEquals(
            "https://example.org/img/1.jpg",
            SourceTemplates.resolveUrl("https://example.org", "/img/1.jpg"),
        )
        assertEquals(
            "https://example.org/img/1.jpg",
            SourceTemplates.resolveUrl("https://example.org/comic/1/", "../../img/1.jpg"),
        )
        assertEquals(
            "https://cdn.example.org/a.jpg",
            SourceTemplates.resolveUrl("https://example.org/x", "//cdn.example.org/a.jpg"),
        )
        assertEquals(
            "https://example.org/img%20a.jpg",
            SourceTemplates.resolveUrl("https://example.org/", " /img a.jpg "),
        )
        assertEquals(
            "https://example.org/ch/1?p=2",
            SourceTemplates.resolveUrl("https://example.org/ch/1", "?p=2"),
        )
        assertEquals(
            "https://example.org/ch/1#top",
            SourceTemplates.resolveUrl("https://example.org/ch/1", "#top"),
        )
    }

    @Test
    fun `resolveUrl rejects unsafe and relative without base`() {
        assertNull(SourceTemplates.resolveUrl("https://example.org", "javascript:alert(1)"))
        assertNull(SourceTemplates.resolveUrl("https://example.org", "data:image/png;base64,AAAA"))
        assertNull(SourceTemplates.resolveUrl("https://example.org", "mailto:a@b.c"))
        assertNull(SourceTemplates.resolveUrl("https://example.org", "  "))
        assertNull(SourceTemplates.resolveUrl(null, "/img/1.jpg"))
        assertNull(SourceTemplates.resolveUrl("ftp://example.org", "a.jpg"))
    }

    @Test
    fun `mergeHeaders overrides case insensitively and headerValue looks up ignoring case`() {
        val merged = SourceTemplates.mergeHeaders(
            mapOf("User-Agent" to "a", "Accept" to "*/*"),
            mapOf("user-agent" to "b"),
            mapOf("Referer" to "https://example.org/"),
        )
        assertEquals(mapOf("user-agent" to "b", "Accept" to "*/*", "Referer" to "https://example.org/"), merged)
        assertEquals("b", SourceTemplates.headerValue(merged, "USER-AGENT"))
        assertEquals("https://example.org/", SourceTemplates.headerValue(merged, "referer"))
        assertNull(SourceTemplates.headerValue(merged, "X-None"))
    }
}
