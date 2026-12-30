package com.zenkit.comics.domain

import org.w3c.dom.Document
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 安全 XML 解析辅助：优先禁用 DOCTYPE（防 XXE 与实体膨胀），解析失败返回 null。
 *
 * 部分实现（例如 Android 自带的 DocumentBuilderFactory）不认识 Apache / SAX 特性，
 * setFeature 会直接抛 ParserConfigurationException；因此逐项容错设置，
 * 并在无法禁用 DOCTYPE 时退回到「不展开实体引用 + 空的外部实体解析器」，
 * 保证设备上仍能解析 ComicInfo.xml / OPF，同时不会去读外部文件或网络。
 */
object SafeXml {
    private const val FEATURE_DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl"
    private const val FEATURE_EXTERNAL_GENERAL = "http://xml.org/sax/features/external-general-entities"
    private const val FEATURE_EXTERNAL_PARAMETER = "http://xml.org/sax/features/external-parameter-entities"

    fun parse(xml: String): Document? {
        if (xml.isBlank()) return null
        return try {
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = false
            val doctypeBlocked = runCatching { factory.setFeature(FEATURE_DISALLOW_DOCTYPE, true) }.isSuccess
            if (!doctypeBlocked) {
                runCatching { factory.isExpandEntityReferences = false }
                runCatching { factory.setFeature(FEATURE_EXTERNAL_GENERAL, false) }
                runCatching { factory.setFeature(FEATURE_EXTERNAL_PARAMETER, false) }
            }
            val builder = factory.newDocumentBuilder()
            if (!doctypeBlocked) {
                builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            }
            builder.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        } catch (_: Exception) {
            null
        }
    }
}
