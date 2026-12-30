package com.zenkit.comics.domain

import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** 从 ComicInfo.xml 提取的元数据。 */
data class ComicInfo(
    val title: String? = null,
    val writer: String? = null,
    val coverPage: String? = null,
)

/** ComicInfo.xml（ComicRack 约定）宽松解析：字段缺失或 XML 异常时返回 null。 */
object ComicInfoParser {
    fun parse(xml: String): ComicInfo? {
        if (xml.isBlank()) return null
        val document = try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                isExpandEntityReferences = false
            }
            factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        } catch (_: Exception) {
            return null
        }
        val root = document.documentElement ?: return null
        val series = root.childText("Series")
        val issueTitle = root.childText("Title")
        val writer = root.childText("Writer")
        val cover = frontCoverPage(root)
        val info = ComicInfo(
            title = series ?: issueTitle,
            writer = writer,
            coverPage = cover,
        )
        return if (info.title == null && info.writer == null && info.coverPage == null) null else info
    }

    private fun frontCoverPage(root: org.w3c.dom.Element): String? {
        val pages = root.getElementsByTagName("Page")
        for (index in 0 until pages.length) {
            val page = pages.item(index) as? org.w3c.dom.Element ?: continue
            val image = page.getAttribute("Image").trim().takeIf { it.isNotEmpty() } ?: continue
            if (page.getAttribute("Type").equals("FrontCover", ignoreCase = true)) return image
        }
        return null
    }

    private fun org.w3c.dom.Element.childText(tag: String): String? {
        val nodes = getElementsByTagName(tag)
        for (index in 0 until nodes.length) {
            val text = nodes.item(index)?.textContent?.trim()
            if (!text.isNullOrEmpty()) return text
        }
        return null
    }
}
