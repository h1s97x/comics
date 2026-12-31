package com.zenkit.comics.domain

/**
 * 书籍格式。archive 类格式（ZIP / RAR / 7Z / EPUB）导入时统一为应用私有目录中的单个归档文件；
 * randomAccess 表示能否低成本随机读取单页（false 时打开漫画不预读全部页尺寸，改为按需解码时记录）。
 */
enum class ComicFormat(val label: String, val randomAccess: Boolean) {
    DIRECTORY("文件夹", true),
    ZIP("ZIP", true),
    CBZ("CBZ", true),
    RAR("RAR", false),
    CBR("CBR", false),
    SEVEN_Z("7Z", false),
    CB7("CB7", false),
    EPUB("EPUB", true),
    ONLINE("在线", false),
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
    /** 在线漫画所属图源 id；本地漫画为 null。 */
    val sourceId: String? = null,
    /** 在线漫画的详情页地址；本地漫画为 null。 */
    val remoteUrl: String? = null,
    /** 在线漫画封面地址（可空，用于书架与详情展示）；本地漫画为 null。 */
    val coverUrl: String? = null,
) {
    val isOnline: Boolean get() = format == ComicFormat.ONLINE
}

/** 页级阅读进度（pageIndex 从 0 开始）。 */
data class ReadingProgress(
    val bookId: Long,
    val pageIndex: Int,
    val updatedAt: Long,
    /** 在线漫画最近阅读的章节地址。 */
    val chapterUrl: String? = null,
    /** 在线漫画最近阅读的章节标题。 */
    val chapterTitle: String? = null,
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
