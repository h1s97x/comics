package com.zenkit.comics.data

import com.github.junrar.Archive
import com.github.junrar.exception.RarException
import com.github.junrar.rarfile.FileHeader
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ComicFormat
import com.zenkit.comics.domain.ComicInfo
import com.zenkit.comics.domain.ComicInfoParser
import com.zenkit.comics.domain.ImageFiles
import com.zenkit.comics.domain.PageOrder
import com.zenkit.comics.domain.PathInference
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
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

    /** 扫描 ZIP / CBZ 归档。 */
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

    /** 扫描 RAR / CBR 归档（junrar）：条目名支持 Unicode，ComicInfo.xml 会解压后解析。 */
    fun scanRar(file: File, format: ComicFormat, fallbackName: String): ScannedComic {
        val archive = try {
            Archive(file)
        } catch (e: RarException) {
            throw ArchiveReadException(rarErrorMessage(e), e)
        } catch (e: IOException) {
            throw ArchiveReadException("无法读取 RAR 压缩包：${e.message ?: "文件可能已损坏"}", e)
        }
        archive.use { opened ->
            val encrypted = runCatching { opened.isEncrypted || opened.isPasswordProtected }.getOrDefault(false)
            if (encrypted) throw ArchiveReadException("RAR 压缩包已加密，暂不支持带密码的压缩包")
            val images = ArrayList<String>()
            var comicInfoHeader: FileHeader? = null
            for (header in opened.fileHeaders) {
                if (header.isDirectory) continue
                val name = runCatching { header.fileName }.getOrNull() ?: continue
                val path = ImageFiles.normalizeEntryPath(name)
                if (path.isEmpty() || ImageFiles.isIgnoredPath(path)) continue
                val leaf = path.substringAfterLast('/')
                when {
                    ImageFiles.isImage(leaf) -> images += path
                    ImageFiles.isComicInfo(leaf) && comicInfoHeader == null -> comicInfoHeader = header
                }
            }
            val pages = PageOrder.sortPages(images)
            val info = comicInfoHeader?.let { header ->
                runCatching {
                    val out = ByteArrayOutputStream()
                    opened.extractFile(header, out)
                    out.toByteArray().toString(Charsets.UTF_8)
                }.getOrNull()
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

    /** 扫描 7Z / CB7 归档（commons-compress + xz）：支持 Copy / LZMA / LZMA2 / BZIP2 / Deflate，字典上限 64MB。 */
    fun scanSevenZ(file: File, format: ComicFormat, fallbackName: String): ScannedComic {
        val images = ArrayList<String>()
        var info: ComicInfo? = null
        try {
            SevenZSupport.open(file).use { archive ->
                while (true) {
                    val entry = archive.nextEntry ?: break
                    if (entry.isDirectory || entry.isAntiItem) continue
                    val path = ImageFiles.normalizeEntryPath(entry.name ?: continue)
                    if (path.isEmpty() || ImageFiles.isIgnoredPath(path)) continue
                    val leaf = path.substringAfterLast('/')
                    when {
                        ImageFiles.isImage(leaf) -> images += path
                        ImageFiles.isComicInfo(leaf) && info == null -> {
                            val xml = runCatching {
                                archive.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                            }.getOrNull()
                            info = xml?.let(ComicInfoParser::parse)
                        }
                    }
                }
            }
        } catch (e: IOException) {
            throw SevenZSupport.mapError(e)
        }
        val pages = PageOrder.sortPages(images)
        return ScannedComic(
            format = format,
            title = resolveTitle(info, fallbackName),
            author = info?.writer?.trim()?.takeIf { it.isNotEmpty() },
            pages = pages,
            coverKey = resolveCoverKey(info, pages),
        )
    }

    /** 扫描 EPUB：按 spine 顺序取图片，识别元数据 / 封面并兼容 ComicInfo.xml。 */
    fun scanEpub(file: File, fallbackName: String): ScannedComic = EpubScanner.scan(file, fallbackName)

    /** 打开已导入漫画的页面来源；存在页面索引缓存时优先复用。 */
    fun open(comic: Comic): ComicPageSource {
        val root = File(comic.sourcePath)
        val cached = ComicIndexStore.load(comic.sourcePath)
        return when (comic.format) {
            ComicFormat.DIRECTORY -> {
                val pages = cached ?: scanDirectory(root, comic.title).pages
                DirectoryComicSource(root, pages, pickCover(comic.coverKey, pages))
            }

            ComicFormat.ZIP, ComicFormat.CBZ -> openZip(comic, root, cached)

            // EPUB 没有索引缓存时必须重新按 spine 顺序扫描，否则会退回自然排序而打乱阅读顺序。
            ComicFormat.EPUB -> openZip(comic, root, cached ?: scanEpub(root, comic.title).pages)

            ComicFormat.RAR, ComicFormat.CBR -> {
                val pages = cached ?: scanRar(root, comic.format, comic.title).pages
                RarComicSource(root, pages, pickCover(comic.coverKey, pages))
            }

            ComicFormat.SEVEN_Z, ComicFormat.CB7 -> {
                val pages = cached ?: scanSevenZ(root, comic.format, comic.title).pages
                SevenZComicSource(root, pages, pickCover(comic.coverKey, pages))
            }

            ComicFormat.ONLINE -> error("在线漫画不支持本地页面来源")
        }
    }

    private fun openZip(comic: Comic, root: File, cached: List<String>?): ZipComicSource {
        val zip = ZipFile(root)
        try {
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
            val pages = cached ?: PageOrder.sortPages(images)
            return ZipComicSource(zip, entries, pages, pickCover(comic.coverKey, pages, entries.keys))
        } catch (e: Exception) {
            runCatching { zip.close() }
            throw e
        }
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

    /** 按 ComicInfo 的封面名匹配页面（精确、忽略大小写、按路径后缀）；匹配不到返回 null。 */
    internal fun matchCover(raw: String?, pages: List<String>): String? {
        val cover = raw?.let { ImageFiles.normalizeEntryPath(it) }
        if (!cover.isNullOrEmpty()) {
            pages.firstOrNull { it == cover }?.let { return it }
            pages.firstOrNull { it.equals(cover, ignoreCase = true) }?.let { return it }
            pages.firstOrNull { it.endsWith("/$cover", ignoreCase = true) }?.let { return it }
        }
        return null
    }

    private fun resolveCoverKey(info: ComicInfo?, pages: List<String>): String? =
        matchCover(info?.coverPage, pages) ?: pages.firstOrNull()

    /**
     * 打开时确定封面：沿用入库时记录的封面（必须在页面列表或归档条目里，兼容 EPUB 的清单封面），
     * 记录失效时退回第一页。
     */
    private fun pickCover(
        stored: String?,
        pages: List<String>,
        extraKeys: Collection<String> = emptyList(),
    ): String? = stored?.takeIf { it in pages || it in extraKeys } ?: pages.firstOrNull()
}
