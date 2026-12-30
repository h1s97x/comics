package com.zenkit.comics.data

import com.zenkit.comics.domain.PageSize
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * 由导入源路径推导暂存目录：源为 `<staging>/source`（文件夹）或 `<staging>/source/archive.xxx`（归档）时返回 `<staging>`；
 * 其它路径（例如单测里的临时目录）返回 null，此时不启用磁盘缓存。
 */
private const val SOURCE_DIR_NAME = "source"

internal fun stagingDirOf(sourcePath: String): File? {
    val file = File(sourcePath)
    val parent = file.parentFile ?: return null
    return when {
        parent.name == SOURCE_DIR_NAME -> parent.parentFile
        file.name == SOURCE_DIR_NAME -> parent
        else -> null
    }
}

/** 页面索引磁盘缓存（`<staging>/index.v1`）：打开大压缩包时直接复用导入阶段已建立的页面顺序。 */
object ComicIndexStore {
    private const val FILE_NAME = "index.v1"

    fun load(sourcePath: String): List<String>? {
        val file = indexFile(sourcePath) ?: return null
        if (!file.isFile) return null
        val pages = runCatching { file.readLines(Charsets.UTF_8) }.getOrNull()
            ?.filter { it.isNotEmpty() && '\t' !in it }
            ?: return null
        return pages.takeIf { it.isNotEmpty() }
    }

    fun save(sourcePath: String, pages: List<String>) {
        val file = indexFile(sourcePath) ?: return
        if (pages.isEmpty() || pages.any { it.isEmpty() || '\n' in it || '\r' in it || '\t' in it }) return
        runCatching { writeAtomically(file, pages.joinToString("\n")) }
    }

    private fun indexFile(sourcePath: String): File? = stagingDirOf(sourcePath)?.let { File(it, FILE_NAME) }
}

/** 页面尺寸磁盘缓存（`<staging>/sizes.v1`）：记录已解码过的页面宽高，重开时无需再读图片头。 */
object PageSizeStore {
    private const val FILE_NAME = "sizes.v1"

    fun load(sourcePath: String): Map<Int, PageSize> {
        val file = sizeFile(sourcePath) ?: return emptyMap()
        if (!file.isFile) return emptyMap()
        val lines = runCatching { file.readLines(Charsets.UTF_8) }.getOrNull() ?: return emptyMap()
        val result = HashMap<Int, PageSize>()
        for (line in lines) {
            val parts = line.split('\t')
            if (parts.size != 3) continue
            val index = parts[0].toIntOrNull() ?: continue
            val width = parts[1].toIntOrNull() ?: continue
            val height = parts[2].toIntOrNull() ?: continue
            if (index >= 0 && width > 0 && height > 0) result[index] = PageSize(width, height)
        }
        return result
    }

    /** 追加一条页面尺寸记录（线程安全，按行追加）。 */
    @Synchronized
    fun append(sourcePath: String, index: Int, size: PageSize) {
        if (index < 0 || size.width <= 0 || size.height <= 0) return
        val file = sizeFile(sourcePath) ?: return
        if (file.parentFile?.isDirectory != true) return
        runCatching {
            FileOutputStream(file, true).bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write("$index\t${size.width}\t${size.height}")
                writer.newLine()
            }
        }
    }

    private fun sizeFile(sourcePath: String): File? = stagingDirOf(sourcePath)?.let { File(it, FILE_NAME) }
}

private fun writeAtomically(file: File, content: String) {
    val temp = File(file.parentFile, file.name + ".tmp")
    temp.writeText(content, Charsets.UTF_8)
    if (!temp.renameTo(file)) {
        file.delete()
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IOException("无法写入 ${file.name}")
        }
    }
}
