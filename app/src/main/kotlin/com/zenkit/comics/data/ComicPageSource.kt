package com.zenkit.comics.data

import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** 漫画页面读取来源：已解包目录或 ZIP / CBZ 归档。纯 java.io / java.util.zip 实现，可直接在 JVM 单测中覆盖。 */
interface ComicPageSource : Closeable {
    /** 按自然顺序排好的图片条目相对路径。 */
    val pages: List<String>

    /** 封面条目相对路径；没有图片时为 null。 */
    val coverKey: String?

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
