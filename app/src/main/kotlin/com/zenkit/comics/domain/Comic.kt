package com.zenkit.comics.domain

/** 书籍格式。M0 支持文件夹与 ZIP / CBZ；RAR / 7Z / EPUB 留待后续。 */
enum class ComicFormat(val label: String) {
    DIRECTORY("文件夹"),
    ZIP("ZIP"),
    CBZ("CBZ"),
}

/** 书架排序方式。 */
enum class ShelfSort(val label: String) {
    RECENT_READ("最近阅读"),
    RECENT_IMPORTED("最近导入"),
    TITLE("标题"),
    AUTHOR("作者"),
}

data class Comic(
    val id: Long,
    val title: String,
    val author: String?,
    val format: ComicFormat,
    /** 应用私有存储中的源路径：文件夹为目录，压缩包为归档文件。 */
    val sourcePath: String,
    /** 封面图片在目录 / 压缩包内的相对路径。 */
    val coverKey: String?,
    val pageCount: Int,
    val importedAt: Long,
    val lastReadAt: Long?,
)

/** 页级阅读进度（pageIndex 从 0 开始）。 */
data class ReadingProgress(
    val bookId: Long,
    val pageIndex: Int,
    val updatedAt: Long,
)

/** 页级书签。 */
data class Bookmark(
    val id: Long,
    val bookId: Long,
    val pageIndex: Int,
    val createdAt: Long,
)

/** 书架条目：漫画 + 最近阅读进度（未读过为 null）。 */
data class ShelfComic(
    val comic: Comic,
    val progress: ReadingProgress?,
) {
    val currentPage: Int get() = (progress?.pageIndex ?: 0).coerceIn(0, (comic.pageCount - 1).coerceAtLeast(0))

    val percent: Float get() = PageProgress.percent(progress?.pageIndex, comic.pageCount)

    val lastReadAt: Long? get() = progress?.updatedAt ?: comic.lastReadAt

    val isStarted: Boolean get() = progress != null
}

object PageProgress {
    /** 已读比例：未开始为 0，读到最后一页为 100%。 */
    fun percent(pageIndex: Int?, pageCount: Int): Float {
        if (pageIndex == null || pageCount <= 0) return 0f
        val page = pageIndex.coerceIn(0, pageCount - 1)
        return ((page + 1).toFloat() / pageCount).coerceIn(0f, 1f)
    }

    fun percentText(percent: Float): String = "${(percent * 100).toInt().coerceIn(0, 100)}%"
}
