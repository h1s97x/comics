package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ComicInfoParserTest {
    @Test
    fun `series writer and front cover are parsed`() {
        val info = ComicInfoParser.parse(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
              <Series>灌篮高手</Series>
              <Title>第 1 卷</Title>
              <Writer>井上雄彦</Writer>
              <Pages>
                <Page Image="001.jpg" />
                <Page Image="cover.jpg" Type="FrontCover" />
              </Pages>
            </ComicInfo>
            """.trimIndent(),
        )

        assertNotNull(info)
        assertEquals("灌篮高手", info.title)
        assertEquals("井上雄彦", info.writer)
        assertEquals("cover.jpg", info.coverPage)
    }

    @Test
    fun `title is used when series is missing`() {
        val info = ComicInfoParser.parse("<ComicInfo><Title>单行本</Title></ComicInfo>")

        assertNotNull(info)
        assertEquals("单行本", info.title)
        assertNull(info.writer)
        assertNull(info.coverPage)
    }

    @Test
    fun `blank or malformed xml returns null`() {
        assertNull(ComicInfoParser.parse(""))
        assertNull(ComicInfoParser.parse("   "))
        assertNull(ComicInfoParser.parse("<ComicInfo>"))
        assertNull(ComicInfoParser.parse("not xml at all"))
    }

    @Test
    fun `xml without known fields returns null`() {
        assertNull(ComicInfoParser.parse("<ComicInfo><Pages><Page Image=\"001.jpg\" /></Pages></ComicInfo>"))
    }

    @Test
    fun `doctype declarations are rejected`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE ComicInfo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <ComicInfo><Series>&xxe;</Series></ComicInfo>
        """.trimIndent()

        assertNull(ComicInfoParser.parse(xml))
    }

    @Test
    fun `front cover type is matched case insensitively and trimmed`() {
        val info = ComicInfoParser.parse(
            "<ComicInfo><Pages><Page Image=\" c.jpg \" Type=\"frontcover\" /></Pages></ComicInfo>",
        )

        assertNotNull(info)
        assertEquals("c.jpg", info.coverPage)
    }
}
