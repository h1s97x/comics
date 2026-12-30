package com.zenkit.comics.data

import com.zenkit.comics.domain.ComicFormat
import com.zenkit.comics.domain.ComicInfoParser
import com.zenkit.comics.domain.ImageFiles
import com.zenkit.comics.domain.PageOrder
import com.zenkit.comics.domain.PathInference
import com.zenkit.comics.domain.SafeXml
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * EPUB 扫描（纯 java.util.zip + javax.xml，不引入第三方库）：
 * 按 META-INF/container.xml → OPF → spine 顺序收集 XHTML 中引用的图片，识别 EPUB 元数据与封面，
 * 并兼容 ComicInfo.xml；OPF 解析失败或 spine 没有任何图片时，退回包内全部图片按自然顺序排序。
 * 仅支持图片型 EPUB，纯文字（无图片）EPUB 会得到空页列表。
 */
object EpubScanner {
    private const val CONTAINER_PATH = "META-INF/container.xml"
    private const val MAX_TEXT_CHARS = 4 * 1024 * 1024

    private val IMAGE_REF = Regex(
        """<(?:img|image)\b[^>]*?\b(?:xlink:)?(?:src|href)\s*=\s*(?:"([^"]+)"|'([^']+)')""",
        RegexOption.IGNORE_CASE,
    )

    private data class ManifestItem(val href: String, val mediaType: String, val properties: String)

    private data class EpubMetadata(
        val title: String?,
        val creator: String?,
        val cover: String?,
        val spine: List<String>,
    )

    private data class SpineImages(val pages: List<String>, val metadata: EpubMetadata?)

    fun scan(file: File, fallbackName: String): ScannedComic {
        ZipFile(file).use { zip ->
            val entries = LinkedHashMap<String, ZipEntry>()
            val iterator = zip.entries()
            while (iterator.hasMoreElements()) {
                val entry = iterator.nextElement()
                if (entry.isDirectory) continue
                val path = ImageFiles.normalizeEntryPath(entry.name)
                if (path.isEmpty() || ImageFiles.isIgnoredPath(path)) continue
                entries.putIfAbsent(path, entry)
            }
            val parsed = runCatching { readSpineImages(zip, entries) }.getOrNull()
            val pages = parsed?.pages?.takeIf { it.isNotEmpty() }
                ?: PageOrder.sortPages(entries.keys.filter { ImageFiles.isImage(it.substringAfterLast('/')) })
            val metadata = parsed?.metadata
            val info = entries.entries
                .firstOrNull { ImageFiles.isComicInfo(it.key.substringAfterLast('/')) }
                ?.let { (_, entry) -> runCatching { readText(zip, entry) }.getOrNull() }
                ?.let(ComicInfoParser::parse)
            val title = info?.title?.trim()?.takeIf { it.isNotEmpty() }
                ?: metadata?.title?.trim()?.takeIf { it.isNotEmpty() }
                ?: PathInference.inferTitle(fallbackName)
            val author = info?.writer?.trim()?.takeIf { it.isNotEmpty() }
                ?: metadata?.creator?.trim()?.takeIf { it.isNotEmpty() }
            val cover = ComicScanner.matchCover(info?.coverPage, pages)
                ?: metadata?.cover?.takeIf {
                    it in entries && ImageFiles.isImage(it.substringAfterLast('/'))
                }
                ?: pages.firstOrNull()
            return ScannedComic(
                format = ComicFormat.EPUB,
                title = title,
                author = author,
                pages = pages,
                coverKey = cover,
            )
        }
    }

    private fun readSpineImages(zip: ZipFile, entries: Map<String, ZipEntry>): SpineImages {
        val metadata = readMetadata(zip, entries) ?: return SpineImages(emptyList(), null)
        val images = ArrayList<String>()
        for (href in metadata.spine) {
            val leaf = href.substringAfterLast('/')
            if (ImageFiles.isImage(leaf)) {
                if (href in entries) images += href
                continue
            }
            val entry = entries[href] ?: continue
            val html = runCatching { readText(zip, entry) }.getOrNull() ?: continue
            val baseDir = href.substringBeforeLast('/', "")
            for (match in IMAGE_REF.findAll(html)) {
                val reference = match.groupValues[1].ifEmpty { match.groupValues[2] }
                val resolved = resolveArchivePath(reference, baseDir)
                if (resolved in entries && ImageFiles.isImage(resolved.substringAfterLast('/'))) {
                    images += resolved
                }
            }
        }
        return SpineImages(images.distinct(), metadata)
    }

    private fun readMetadata(zip: ZipFile, entries: Map<String, ZipEntry>): EpubMetadata? {
        val containerEntry = entries[CONTAINER_PATH] ?: return null
        val containerDoc = SafeXml.parse(readText(zip, containerEntry)) ?: return null
        val rootfile = elements(containerDoc, "rootfile").firstOrNull() ?: return null
        val opfPath = attr(rootfile, "full-path")?.let { resolveArchivePath(it, "") } ?: return null
        val opfEntry = entries[opfPath] ?: return null
        val opf = SafeXml.parse(readText(zip, opfEntry)) ?: return null
        val opfDir = opfPath.substringBeforeLast('/', "")

        val manifest = LinkedHashMap<String, ManifestItem>()
        var coverByProperty: String? = null
        for (item in elements(opf, "item")) {
            val id = attr(item, "id") ?: continue
            val href = attr(item, "href") ?: continue
            val resolved = resolveArchivePath(href, opfDir)
            val properties = attr(item, "properties").orEmpty()
            val mediaType = attr(item, "media-type").orEmpty()
            manifest[id] = ManifestItem(resolved, mediaType, properties)
            if (properties.split(' ', '\t', '\n').any { it.equals("cover-image", ignoreCase = true) }) {
                coverByProperty = resolved
            }
        }
        val coverById = elements(opf, "meta")
            .firstOrNull { attr(it, "name").equals("cover", ignoreCase = true) }
            ?.let { attr(it, "content") }
        val cover = coverByProperty
            ?: coverById?.let { manifest[it]?.href }
            ?: manifest.values.firstOrNull { item ->
                item.mediaType.startsWith("image/", ignoreCase = true) &&
                    item.href.substringAfterLast('/').substringBeforeLast('.').contains("cover", ignoreCase = true)
            }?.href

        val title = text(elements(opf, "title"))
        val creator = text(elements(opf, "creator"))
        val spine = elements(opf, "itemref").mapNotNull { attr(it, "idref") }.mapNotNull { manifest[it]?.href }
        return EpubMetadata(title, creator, cover, spine)
    }

    private fun text(elements: List<Element>): String? = elements.firstNotNullOfOrNull { element ->
        element.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun elements(doc: Document, localName: String): List<Element> {
        val nodes = doc.getElementsByTagName("*")
        val result = ArrayList<Element>()
        for (index in 0 until nodes.length) {
            val element = nodes.item(index) as? Element ?: continue
            if (element.nodeName.substringAfter(':').equals(localName, ignoreCase = true)) result += element
        }
        return result
    }

    private fun attr(element: Element, localName: String): String? {
        val attributes = element.attributes
        for (index in 0 until attributes.length) {
            val attribute = attributes.item(index) ?: continue
            if (attribute.nodeName.substringAfter(':').equals(localName, ignoreCase = true)) {
                return attribute.nodeValue
            }
        }
        return null
    }

    private fun readText(zip: ZipFile, entry: ZipEntry): String =
        zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { reader ->
            val builder = StringBuilder()
            val buffer = CharArray(8192)
            while (builder.length < MAX_TEXT_CHARS) {
                val read = reader.read(buffer)
                if (read < 0) break
                builder.append(buffer, 0, read)
            }
            builder.toString()
        }

    /**
     * 把 EPUB 内的相对引用（允许 ../、./、%xx 转义与 #片段 / ?查询）解析为相对归档根目录的路径。
     * @param baseDir 引用所在文件相对归档根目录的目录（不含末尾 /）。
     */
    internal fun resolveArchivePath(reference: String, baseDir: String): String {
        val raw = percentDecode(reference.substringBefore('#').substringBefore('?'))
        val unified = raw.replace('\\', '/')
        val segments = ArrayList<String>()
        if (!unified.startsWith("/") && baseDir.isNotEmpty()) {
            segments += baseDir.split('/').filter { it.isNotEmpty() }
        }
        for (segment in unified.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.size - 1)
                else -> segments += segment
            }
        }
        return segments.joinToString("/")
    }

    /** 只解码 %xx 字节，不把 + 当作空格（与 URLDecoder 不同）。 */
    private fun percentDecode(value: String): String {
        if ('%' !in value) return value
        val bytes = ByteArrayOutputStream()
        val text = StringBuilder()
        fun flushText() {
            if (text.isNotEmpty()) {
                bytes.write(text.toString().toByteArray(Charsets.UTF_8))
                text.setLength(0)
            }
        }
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '%' && index + 2 < value.length) {
                val hex = value.substring(index + 1, index + 3).toIntOrNull(16)
                if (hex != null) {
                    flushText()
                    bytes.write(hex)
                    index += 3
                    continue
                }
            }
            text.append(char)
            index++
        }
        flushText()
        return bytes.toByteArray().toString(Charsets.UTF_8)
    }
}
