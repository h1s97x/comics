package com.zenkit.comics.domain

/** 图片文件名与路径规则：识别图片、忽略隐藏文件与 macOS 元数据目录。 */
object ImageFiles {
    private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    fun isImage(name: String): Boolean {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return false
        return name.substring(dot + 1).lowercase() in EXTENSIONS
    }

    fun isComicInfo(name: String): Boolean = name.equals("ComicInfo.xml", ignoreCase = true)

    fun isIgnoredSegment(segment: String): Boolean =
        segment.isEmpty() || segment.startsWith(".") || segment.equals("__MACOSX", ignoreCase = true)

    /** 把 ZIP 条目路径规范成以 `/` 分隔的相对路径，去掉前导 `./` 与 `/`。 */
    fun normalizeEntryPath(path: String): String {
        val unified = path.replace('\\', '/')
        var start = 0
        while (start < unified.length) {
            when {
                unified.startsWith("./", start) -> start += 2
                unified[start] == '/' -> start++
                else -> break
            }
        }
        return unified.substring(start)
    }

    /** 路径中任一段是隐藏目录 / 文件（. 开头或 __MACOSX）时忽略。 */
    fun isIgnoredPath(path: String): Boolean = path.split('/').any { isIgnoredSegment(it) }
}

/** 页面条目过滤与自然排序。 */
object PageOrder {
    fun sortPages(paths: Collection<String>): List<String> = paths
        .map { ImageFiles.normalizeEntryPath(it) }
        .filter { it.isNotEmpty() && !ImageFiles.isIgnoredPath(it) && ImageFiles.isImage(it.substringAfterLast('/')) }
        .sortedWith(NaturalOrder)
}
