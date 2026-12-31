package com.zenkit.comics.domain.source

/** 自研 JSON 图源规则格式的当前版本号（顶层 `format` 字段必须与它一致）。 */
const val SOURCE_FORMAT_VERSION = 1

/** 首页 / 章节页图片的 Referer 策略取值：使用章节页地址。 */
const val REFERER_CHAPTER = "chapter"

/** 首页 / 章节页图片的 Referer 策略取值：使用漫画详情页地址。 */
const val REFERER_DETAIL = "detail"

/** 首页 / 章节页图片的 Referer 策略取值：不发送 Referer。 */
const val REFERER_NONE = "none"

/** 解析并校验通过的一份图源规则。字段含义见 README「在线图源规则格式」。 */
data class SourceRule(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val baseUrl: String?,
    val charset: String,
    val headers: Map<String, String>,
    val referer: String?,
    val search: SourceSearchRule,
    val detail: SourceDetailRule,
    val chapters: SourceListRule,
    val pages: SourcePagesRule,
)

/** 搜索请求：GET / POST，`{keyword}` 与 `{page}` 为占位符。 */
data class SourceSearchRule(
    val url: String,
    val method: String,
    val body: String?,
    val headers: Map<String, String>,
    val items: SourceListRule,
    val maxResults: Int,
) {
    companion object {
        const val DEFAULT_MAX_RESULTS = 50
        const val MAX_RESULTS = 200
    }
}

/** 详情页抓取与元数据抽取的正则；`url` 为空时使用搜索 / 章节条目自带的地址。 */
data class SourceDetailRule(
    val urlTemplate: String?,
    val titleRegex: String?,
    val authorRegex: String?,
    val coverRegex: String?,
    val descriptionRegex: String?,
    val tagsRegex: String?,
    val headers: Map<String, String>,
)

/**
 * 通用列表抽取规则（搜索条目、章节列表）。
 * `url` / `title` / `cover` / `author` / `group` 为正则捕获组编号（从 1 开始）。
 */
data class SourceListRule(
    val regex: String,
    val urlGroup: Int,
    val titleGroup: Int,
    val coverGroup: Int?,
    val authorGroup: Int?,
    val groupGroup: Int?,
    val reverse: Boolean,
    val urlTemplate: String?,
    val limit: Int,
) {
    companion object {
        const val DEFAULT_LIMIT = 500
        const val MAX_LIMIT = 2000
    }
}

/** 章节页图片列表规则：分页、懒加载拆分、URL 模板与图片请求头。 */
data class SourcePagesRule(
    val imagesRegex: String,
    val urlTemplate: String?,
    val splitSeparator: String?,
    val downloadHeaders: Map<String, String>,
    val downloadReferer: String,
    val pagination: SourcePaginationRule?,
    val maxImages: Int,
) {
    companion object {
        const val DEFAULT_MAX_IMAGES = 300
        const val MAX_IMAGES = 1000
    }
}

/** 章节页分页方式。 */
sealed interface SourcePaginationRule {
    val maxPages: Int

    /** URL 模板分页：`{page}` 从 2 递增到 maxPages。 */
    data class Template(val urlTemplate: String, override val maxPages: Int) : SourcePaginationRule

    /** 下一页链接分页：在当前页 HTML 中用正则找下一页地址。 */
    data class NextLink(val nextRegex: String, override val maxPages: Int) : SourcePaginationRule

    companion object {
        const val DEFAULT_MAX_PAGES = 10
        const val MAX_PAGES = 50
    }
}

/** 搜索结果条目（URL 已解析为绝对地址）。 */
data class SourceSearchItem(
    val title: String,
    val url: String,
    val coverUrl: String? = null,
    val author: String? = null,
)

/** 章节条目。 */
data class SourceChapter(
    val title: String,
    val url: String,
    val group: String? = null,
)

/** 漫画详情与元数据。 */
data class SourceComicDetail(
    val title: String,
    val author: String? = null,
    val coverUrl: String? = null,
    val description: String? = null,
    val tags: List<String> = emptyList(),
    val chapters: List<SourceChapter> = emptyList(),
)

/** 图片地址与随请求发送的请求头（已合并图源默认请求头、下载请求头与 Referer）。 */
data class SourceImage(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
)

/** 已导入图源的列表摘要（不包含规则正文）。 */
data class SourceSummary(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val enabled: Boolean,
    val importedAt: Long,
    val updatedAt: Long,
)
