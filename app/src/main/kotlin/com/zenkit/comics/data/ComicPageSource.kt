package com.zenkit.comics.data

import com.github.junrar.Archive
import com.github.junrar.exception.RarException
import com.github.junrar.rarfile.FileHeader
import com.zenkit.comics.domain.ImageFiles
import org.apache.commons.compress.MemoryLimitException
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * 漫画页面读取来源：已解包目录或 ZIP / CBZ / RAR / 7Z / EPUB 归档。
 * 归档实现只用 java.io / java.util.zip / commons-compress / junrar，可直接在 JVM 单测中覆盖。
 */
interface ComicPageSource : Closeable {
    /** 按自然顺序排好的图片条目相对路径。 */
    val pages: List<String>

    /** 封面条目相对路径；没有图片时为 null。 */
    val coverKey: String?

    /** 为 true 表示每次 open 都会整条解压：解码端应一次读完整页字节后复用，避免重复解压。 */
    val materializeOnOpen: Boolean get() = false

    fun openPage(pageIndex: Int): InputStream

    fun openEntry(key: String): InputStream

    override fun close() {}
}

class DirectoryComicSource(
    private val root: File,
    override val pages: List<String>,
    override val coverKey: String?,
) : ComicPageSource {
    override fun openPage(pageIndex: Int): InputStream = openEntry(pages[pageIndex])

    override fun openEntry(key: String): InputStream = FileInputStream(File(root, key))
}

class ZipComicSource(
    private val zip: ZipFile,
    private val entries: Map<String, ZipEntry>,
    override val pages: List<String>,
    override val coverKey: String?,
) : ComicPageSource {
    override fun openPage(pageIndex: Int): InputStream = openEntry(pages[pageIndex])

    override fun openEntry(key: String): InputStream {
        val entry = entries[key] ?: throw IllegalArgumentException("归档中不存在条目：$key")
        return zip.getInputStream(entry)
    }

    override fun close() {
        zip.close()
    }
}

/**
 * RAR / CBR 页面来源（junrar，UnRar License，仅用于解压）。
 * junrar 读取固实（solid）归档时会保持顺序状态，因此所有读取经同一把锁串行化，并整页解压到内存字节数组返回。
 */
class RarComicSource(
    private val file: File,
    override val pages: List<String>,
    override val coverKey: String?,
) : ComicPageSource {
    private val lock = Any()
    private var archive: Archive? = null
    private val headers = HashMap<String, FileHeader>()

    override val materializeOnOpen: Boolean get() = true

    override fun openPage(pageIndex: Int): InputStream = openEntry(pages[pageIndex])

    override fun openEntry(key: String): InputStream {
        synchronized(lock) {
            val resolved = archive()
            val header = headers[key] ?: throw IllegalArgumentException("归档中不存在条目：$key")
            val capacity = header.fullUnpackSize.coerceIn(0L, 4L * 1024 * 1024).toInt()
            val out = ByteArrayOutputStream(capacity)
            try {
                resolved.extractFile(header, out)
            } catch (e: RarException) {
                throw ArchiveReadException(rarErrorMessage(e), e)
            } catch (e: IOException) {
                throw ArchiveReadException("读取 RAR 失败：${e.message ?: "文件可能已损坏"}", e)
            }
            return ByteArrayInputStream(out.toByteArray())
        }
    }

    private fun archive(): Archive {
        archive?.let { return it }
        val opened = try {
            Archive(file)
        } catch (e: RarException) {
            throw ArchiveReadException(rarErrorMessage(e), e)
        } catch (e: IOException) {
            throw ArchiveReadException("无法读取 RAR 压缩包：${e.message ?: "文件可能已损坏"}", e)
        }
        val encrypted = runCatching { opened.isEncrypted || opened.isPasswordProtected }.getOrDefault(false)
        if (encrypted) {
            runCatching { opened.close() }
            throw ArchiveReadException("RAR 压缩包已加密，暂不支持带密码的压缩包")
        }
        for (header in opened.fileHeaders) {
            if (header.isDirectory) continue
            val name = runCatching { header.fileName }.getOrNull() ?: continue
            val path = ImageFiles.normalizeEntryPath(name)
            if (path.isEmpty() || ImageFiles.isIgnoredPath(path)) continue
            headers.putIfAbsent(path, header)
        }
        archive = opened
        return opened
    }

    override fun close() {
        synchronized(lock) {
            runCatching { archive?.close() }
            archive = null
            headers.clear()
        }
    }
}

/**
 * 7Z / CB7 页面来源（Apache Commons Compress + XZ for Java）。
 * 每次读取新开 SevenZFile 顺序定位到目标条目再解压到内存；字典上限 64MB，经同一把锁串行执行避免并发占用大内存。
 */
class SevenZComicSource(
    private val file: File,
    override val pages: List<String>,
    override val coverKey: String?,
) : ComicPageSource {
    private val lock = Any()

    override val materializeOnOpen: Boolean get() = true

    override fun openPage(pageIndex: Int): InputStream = openEntry(pages[pageIndex])

    override fun openEntry(key: String): InputStream {
        synchronized(lock) {
            return ByteArrayInputStream(SevenZSupport.readEntry(file, key))
        }
    }
}

/** 7Z 读取辅助：统一内存上限与错误映射，扫描与按需读页共用。 */
internal object SevenZSupport {
    /** LZMA / LZMA2 解压字典内存上限（KiB），超过时拒绝打开而不是冒 OOM 风险。 */
    const val MEMORY_LIMIT_KIB = 64 * 1024

    fun open(file: File): SevenZFile = try {
        SevenZFile.builder()
            .setFile(file)
            .setMaxMemoryLimitKiB(MEMORY_LIMIT_KIB)
            .get()
    } catch (e: IOException) {
        throw mapError(e)
    }

    fun mapError(error: Throwable): ArchiveReadException = when {
        error is ArchiveReadException -> error
        error is PasswordRequiredException -> ArchiveReadException("7Z 压缩包已加密，暂不支持带密码的压缩包", error)
        error is MemoryLimitException ->
            ArchiveReadException("7Z 压缩包的字典大小超过 ${MEMORY_LIMIT_KIB / 1024}MB 内存上限，暂不支持", error)

        error.message?.contains("Unsupported compression method") == true ->
            ArchiveReadException("7Z 使用了不支持的压缩方式（如 PPMd），暂不支持", error)

        else -> ArchiveReadException("无法读取 7Z 压缩包，文件可能已损坏（${error.message ?: error.javaClass.simpleName}）", error)
    }

    /** 顺序定位到指定条目并读出全部字节；条目不存在时抛 IllegalArgumentException。 */
    fun readEntry(file: File, key: String): ByteArray {
        try {
            open(file).use { archive ->
                while (true) {
                    val entry = archive.nextEntry ?: break
                    if (entry.isDirectory || entry.isAntiItem) continue
                    val path = ImageFiles.normalizeEntryPath(entry.name ?: continue)
                    if (path == key) {
                        return archive.getInputStream(entry).use { it.readBytes() }
                    }
                }
            }
        } catch (e: IOException) {
            throw mapError(e)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: RuntimeException) {
            throw mapError(e)
        }
        throw IllegalArgumentException("归档中不存在条目：$key")
    }
}
