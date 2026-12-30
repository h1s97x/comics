package com.zenkit.comics.data

import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ComicFormat
import com.zenkit.comics.domain.ComicInfo
import com.zenkit.comics.domain.ComicInfoParser
import com.zenkit.comics.domain.ImageFiles
import com.zenkit.comics.domain.PageOrder
import com.zenkit.comics.domain.PathInference
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** 扫描结果：页面顺序、封面条目与解析到的元数据。 */
data class ScannedComic(
    val format: ComicFormat,
    val title: String,
    val author: String?,
    val pages: List<String>,
    val coverKey: String?,
)

/** 目录 / 归档扫描与打开：导入阶段用于建立页面索引，阅读阶段用于重新得到页面来源。 */
object ComicScanner {
    private const val COMIC_INFO = "ComicInfo.xml"

    fun scanDirectory(root: File, fallbackName: String): ScannedComic {
        val images = ArrayList<String>()
        var comicInfoPath: String? = null
        collectDirectory(root, root, images) { relative -> if (comicInfoPath == null) comicInfoPath = relative }
        val pages = PageOrder.sortPages(images)
        val info = comicInfoPath?.let { path -> runCatching { File(root, path).readText() }.getOrNull() }
            ?.let(ComicInfoParser::parse)
        return ScannedComic(
            format = ComicFormat.DIRECTORY,
            title = resolveTitle(info, fallbackName),
            author = info?.writer?.trim()?.takeIf { it.isNotEmpty() },
            pages = pages,
            coverKey = resolveCoverKey(info, pages),
        )
    }

    fun scanArchive(file: File, format: ComicFormat, fallbackName: String): ScannedComic {
        ZipFile(file).use { zip ->
            val images = ArrayList<String>()
            var comicInfoEntry: ZipEntry? = null
            val iterator = zip.entries()
            while (iterator.hasMoreElements()) {
                val entry = iterator.nextElement()
                if (entry.isDirectory) continue
                val path = ImageFiles.normalizeEntryPath(entry.name)
                if (path.isEmpty() || ImageFiles.isIgnoredPath(path)) continue
                val leaf = path.substringAfterLast('/')
                when {
                    ImageFiles.isImage(leaf) -> images += path
                    ImageFiles.isComicInfo(leaf) && comicInfoEntry == null -> comicInfoEntry = entry
                }
            }
            val pages = PageOrder.sortPages(images)
            val info = comicInfoEntry?.let { entry ->
                runCatching { zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrNull()
            }?.let(ComicInfoParser::parse)
            return ScannedComic(
                format = format,
                title = resolveTitle(info, fallbackName),
                author = info?.writer?.trim()?.takeIf { it.isNotEmpty() },
                pages = pages,
                coverKey = resolveCoverKey(info, pages),
            )
        }
    }

    /** 打开已导入漫画的页面来源（目录或 ZIP / CBZ）。 */
    fun open(comic: Comic): ComicPageSource {
        val root = File(comic.sourcePath)
        if (comic.format == ComicFormat.DIRECTORY) {
            val scanned = scanDirectory(root, comic.title)
            return DirectoryComicSource(root, scanned.pages, comic.coverKey ?: scanned.coverKey)
        }
        val zip = ZipFile(root)
        val entries = HashMap<String, ZipEntry>()
        val images = ArrayList<String>()
        val iterator = zip.entries()
        while (iterator.hasMoreElements()) {
            val entry = iterator.nextElement()
            if (entry.isDirectory) continue
            val path = ImageFiles.normalizeEntryPath(entry.name)
            if (path.isEmpty() || ImageFiles.isIgnoredPath(path)) continue
            entries[path] = entry
            if (ImageFiles.isImage(path.substringAfterLast('/'))) images += path
        }
        val pages = PageOrder.sortPages(images)
        val cover = comic.coverKey?.takeIf { it in pages } ?: pages.firstOrNull()
        return ZipComicSource(zip, entries, pages, cover)
    }

    private fun collectDirectory(
        root: File,
        dir: File,
        images: MutableList<String>,
        onComicInfo: (String) -> Unit,
    ) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            val name = child.name
            if (ImageFiles.isIgnoredSegment(name)) continue
            val relative = child.relativeTo(root).invariantSeparatorsPath
            if (child.isDirectory) {
                collectDirectory(root, child, images, onComicInfo)
            } else if (ImageFiles.isImage(name)) {
                images += relative
            } else if (ImageFiles.isComicInfo(name)) {
                onComicInfo(relative)
            }
        }
    }

    private fun resolveTitle(info: ComicInfo?, fallbackName: String): String =
        info?.title?.trim()?.takeIf { it.isNotEmpty() } ?: PathInference.inferTitle(fallbackName)

    private fun resolveCoverKey(info: ComicInfo?, pages: List<String>): String? {
        val cover = info?.coverPage?.let { ImageFiles.normalizeEntryPath(it) }
        if (!cover.isNullOrEmpty()) {
            pages.firstOrNull { it == cover }?.let { return it }
            pages.firstOrNull { it.equals(cover, ignoreCase = true) }?.let { return it }
            pages.firstOrNull { it.endsWith("/$cover", ignoreCase = true) }?.let { return it }
        }
        return pages.firstOrNull()
    }
}
