package com.zenkit.comics.domain

/** 从文件名 / 文件夹名推断标题与可识别的归档格式。 */
object PathInference {
    const val UNTITLED = "未命名漫画"

    /** 只有归档扩展名会被去掉，文件夹名里的点号（如 `Vol.1`）原样保留。 */
    private val ARCHIVE_EXTENSIONS = setOf("zip", "cbz", "cbr", "cb7", "rar", "7z", "epub")

    fun inferTitle(sourceName: String): String {
        val unified = sourceName.replace('\\', '/').trimEnd('/')
        val leaf = unified.substringAfterLast('/').trim()
        val trimmed = if (leaf.startsWith("primary:")) leaf.removePrefix("primary:") else leaf
        val dot = trimmed.lastIndexOf('.')
        val stem = if (dot > 0 && trimmed.substring(dot + 1).lowercase() in ARCHIVE_EXTENSIONS) {
            trimmed.substring(0, dot)
        } else {
            trimmed
        }
        return stem.trim().ifEmpty { UNTITLED }
    }

    /** ZIP / CBZ 归档按扩展名识别；RAR / 7Z / 其它返回 null。 */
    fun archiveFormat(fileName: String): ComicFormat? {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0 || dot == fileName.length - 1) return null
        return when (fileName.substring(dot + 1).lowercase()) {
            "zip" -> ComicFormat.ZIP
            "cbz" -> ComicFormat.CBZ
            else -> null
        }
    }
}
