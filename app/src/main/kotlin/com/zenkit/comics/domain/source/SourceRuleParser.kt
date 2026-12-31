package com.zenkit.comics.domain.source

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import java.nio.charset.Charset

/** 图源规则解析结果：要么是一份合法规则，要么是若干条中文错误说明。 */
sealed interface SourceParseResult {
    data class Valid(val rule: SourceRule) : SourceParseResult

    data class Invalid(val errors: List<String>) : SourceParseResult
}

/**
 * 自研 JSON 图源规则的解析与校验（格式版本 1）。
 * 只做纯文本解析，不发起任何网络请求；错误信息为面向用户的中文说明并带字段路径。
 */
object SourceRuleParser {
    const val MAX_JSON_CHARS = 64 * 1024

    private const val MAX_NAME_LENGTH = 40
    private const val MAX_VERSION_LENGTH = 20
    private const val MAX_DESCRIPTION_LENGTH = 500
    private const val MAX_REGEX_LENGTH = 600
    private const val MAX_HEADER_COUNT = 30
    private const val MAX_HEADER_VALUE = 1024

    private val ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{1,63}$")
    private val HEADER_NAME_REGEX = Regex("^[A-Za-z0-9!#$%&'*+.^_`|~-]+$")

    private val TOP_KEYS = setOf(
        "format", "id", "name", "version", "description", "baseUrl", "charset",
        "headers", "referer", "search", "detail", "chapters", "pages",
    )
    private val SEARCH_KEYS = setOf("url", "method", "body", "headers", "items", "maxResults")
    private val ITEM_LIST_KEYS = setOf("regex", "url", "title", "cover", "author", "urlTemplate", "limit")
    private val CHAPTER_LIST_KEYS = setOf("regex", "url", "title", "group", "reverse", "urlTemplate", "limit")
    private val DETAIL_KEYS = setOf("url", "titleRegex", "authorRegex", "coverRegex", "descriptionRegex", "tagsRegex", "headers")
    private val CHAPTERS_KEYS = setOf("list")
    private val PAGES_KEYS = setOf("images", "urlTemplate", "split", "downloadHeaders", "downloadReferer", "pagination", "maxImages")
    private val PAGINATION_KEYS = setOf("url", "nextRegex", "maxPages")

    fun parse(text: String): SourceParseResult {
        val cleaned = text.trim().removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return SourceParseResult.Invalid(listOf("图源内容为空"))
        if (cleaned.length > MAX_JSON_CHARS) {
            return SourceParseResult.Invalid(listOf("图源 JSON 过大（上限 ${MAX_JSON_CHARS / 1024}KB）"))
        }
        val element = try {
            Json.parseToJsonElement(cleaned)
        } catch (e: Exception) {
            val detail = e.message?.lineSequence()?.firstOrNull()?.take(120) ?: "语法错误"
            return SourceParseResult.Invalid(listOf("不是有效的 JSON：$detail"))
        }
        val root = element as? JsonObject
            ?: return SourceParseResult.Invalid(listOf("图源顶层必须是 JSON 对象"))

        val errors = ArrayList<String>()
        val reader = RuleReader(errors)
        reader.checkKeys(root, TOP_KEYS, "")

        val format = reader.reqInt(root, "format", "")
        if (format != null && format != SOURCE_FORMAT_VERSION) {
            errors += "format 必须为 $SOURCE_FORMAT_VERSION（当前支持的图源格式版本），实际为 $format"
        }
        val id = reader.reqString(root, "id", "")
        if (id != null && !ID_REGEX.matches(id)) {
            errors += "id 需为 2~64 位小写字母、数字、点、下划线或连字符，且以字母或数字开头"
        }
        val name = reader.reqString(root, "name", "")
        if (name != null && name.length > MAX_NAME_LENGTH) {
            errors += "name 不能超过 $MAX_NAME_LENGTH 个字符"
        }
        val version = reader.optString(root, "version", "")?.trim()?.takeIf { it.isNotEmpty() } ?: "1.0"
        if (version.length > MAX_VERSION_LENGTH) errors += "version 不能超过 $MAX_VERSION_LENGTH 个字符"
        val description = reader.optString(root, "description", "")?.trim() ?: ""
        if (description.length > MAX_DESCRIPTION_LENGTH) {
            errors += "description 不能超过 $MAX_DESCRIPTION_LENGTH 个字符"
        }
        val baseUrl = reader.optString(root, "baseUrl", "")?.trim()?.takeIf { it.isNotEmpty() }
        if (baseUrl != null && !isAbsoluteHttpUrl(baseUrl)) {
            errors += "baseUrl 必须是 http:// 或 https:// 开头的地址"
        }
        val charsetName = reader.optString(root, "charset", "")?.trim()?.takeIf { it.isNotEmpty() } ?: "UTF-8"
        if (!runCatching { Charset.isSupported(charsetName) }.getOrDefault(false)) {
            errors += "charset 不受支持：$charsetName"
        }
        val headers = reader.headers(root, "headers", "")
        val referer = reader.optString(root, "referer", "")?.trim()?.takeIf { it.isNotEmpty() }
        if (referer != null) {
            val lower = referer.lowercase()
            if (referer.any { it == '\r' || it == '\n' }) {
                errors += "referer 不能包含换行"
            } else if (!lower.startsWith("http://") && !lower.startsWith("https://") && !referer.contains("{base}")) {
                errors += "referer 必须是 http(s) 地址或包含 {base} 的模板"
            }
        }

        val search = parseSearch(reader, root, baseUrl)
        val detail = parseDetail(reader, root, baseUrl)
        val chapters = parseChapters(reader, root, baseUrl)
        val pages = parsePages(reader, root, baseUrl)

        if (errors.isNotEmpty() || search == null || detail == null || chapters == null || pages == null || id == null || name == null) {
            return SourceParseResult.Invalid(errors.distinct().ifEmpty { listOf("图源规则不完整") })
        }
        return SourceParseResult.Valid(
            SourceRule(
                id = id,
                name = name,
                version = version,
                description = description,
                baseUrl = baseUrl,
                charset = charsetName,
                headers = headers,
                referer = referer,
                search = search,
                detail = detail,
                chapters = chapters,
                pages = pages,
            ),
        )
    }

    fun parseOrNull(text: String): SourceRule? = (parse(text) as? SourceParseResult.Valid)?.rule

    private fun parseSearch(reader: RuleReader, root: JsonObject, baseUrl: String?): SourceSearchRule? {
        val obj = reader.reqObj(root, "search", "") ?: return null
        reader.checkKeys(obj, SEARCH_KEYS, "search")
        val url = reader.reqString(obj, "url", "search")
        val method = reader.optString(obj, "method", "search")?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: "GET"
        if (method != "GET" && method != "POST") reader.errors += "search.method 只支持 GET 或 POST"
        val body = reader.optString(obj, "body", "search")?.takeIf { it.isNotEmpty() }
        if (method == "POST" && body == null) reader.errors += "search.method 为 POST 时 search.body 不能为空"
        if (url != null) {
            val keywordInUrl = url.contains("{keyword}")
            val keywordInBody = body?.contains("{keyword}") == true
            if (!keywordInUrl && !keywordInBody) {
                reader.errors += "search.url 或 search.body 至少一处必须包含 {keyword} 占位符"
            }
            checkUrlOrTemplate(reader, url, "search.url", baseUrl)
        }
        val headers = reader.headers(obj, "headers", "search")
        val itemsObj = reader.reqObj(obj, "items", "search")
        val items = itemsObj?.let { parseList(reader, it, "search.items", ListKind.ITEMS, baseUrl) }
        val maxResults = reader.optInt(obj, "maxResults", "search") ?: SourceSearchRule.DEFAULT_MAX_RESULTS
        if (maxResults !in 1..SourceSearchRule.MAX_RESULTS) {
            reader.errors += "search.maxResults 需在 1~${SourceSearchRule.MAX_RESULTS} 之间"
        }
        if (url == null || items == null) return null
        return SourceSearchRule(
            url = url,
            method = method,
            body = body,
            headers = headers,
            items = items,
            maxResults = maxResults,
        )
    }

    private fun parseDetail(reader: RuleReader, root: JsonObject, baseUrl: String?): SourceDetailRule? {
        val el = root["detail"]
        if (el == null || el is JsonNull) {
            return SourceDetailRule(null, null, null, null, null, null, emptyMap())
        }
        val obj = reader.obj(root, "detail", "") ?: return null
        reader.checkKeys(obj, DETAIL_KEYS, "detail")
        val urlTemplate = reader.optString(obj, "url", "detail")?.trim()?.takeIf { it.isNotEmpty() }
        if (urlTemplate != null) checkUrlOrTemplate(reader, urlTemplate, "detail.url", baseUrl, allowEntryUrl = true)
        val titleRegex = reader.optString(obj, "titleRegex", "detail")?.also {
            reader.regex(it, "detail.titleRegex", emptyList())
        }
        val authorRegex = reader.optString(obj, "authorRegex", "detail")?.also {
            reader.regex(it, "detail.authorRegex", emptyList())
        }
        val coverRegex = reader.optString(obj, "coverRegex", "detail")?.also {
            reader.regex(it, "detail.coverRegex", emptyList())
        }
        val descriptionRegex = reader.optString(obj, "descriptionRegex", "detail")?.also {
            reader.regex(it, "detail.descriptionRegex", emptyList())
        }
        val tagsRegex = reader.optString(obj, "tagsRegex", "detail")?.also {
            reader.regex(it, "detail.tagsRegex", emptyList())
        }
        val headers = reader.headers(obj, "headers", "detail")
        return SourceDetailRule(
            urlTemplate = urlTemplate,
            titleRegex = titleRegex,
            authorRegex = authorRegex,
            coverRegex = coverRegex,
            descriptionRegex = descriptionRegex,
            tagsRegex = tagsRegex,
            headers = headers,
        )
    }

    private fun parseChapters(reader: RuleReader, root: JsonObject, baseUrl: String?): SourceListRule? {
        val obj = reader.reqObj(root, "chapters", "") ?: return null
        reader.checkKeys(obj, CHAPTERS_KEYS, "chapters")
        val list = reader.reqObj(obj, "list", "chapters") ?: return null
        return parseList(reader, list, "chapters.list", ListKind.CHAPTERS, baseUrl)
    }

    private fun parseList(
        reader: RuleReader,
        obj: JsonObject,
        prefix: String,
        kind: ListKind,
        baseUrl: String?,
    ): SourceListRule? {
        reader.checkKeys(obj, if (kind == ListKind.ITEMS) ITEM_LIST_KEYS else CHAPTER_LIST_KEYS, prefix)
        val regexStr = reader.reqString(obj, "regex", prefix)
        val urlGroup = reader.reqInt(obj, "url", prefix)
        val titleGroup = reader.reqInt(obj, "title", prefix)
        val coverGroup = if (kind == ListKind.ITEMS) reader.optInt(obj, "cover", prefix) else null
        val authorGroup = if (kind == ListKind.ITEMS) reader.optInt(obj, "author", prefix) else null
        val groupGroup = if (kind == ListKind.CHAPTERS) reader.optInt(obj, "group", prefix) else null
        val reverse = if (kind == ListKind.CHAPTERS) reader.optBool(obj, "reverse", prefix) ?: false else false
        val urlTemplate = reader.optString(obj, "urlTemplate", prefix)?.trim()?.takeIf { it.isNotEmpty() }
        if (urlTemplate != null) {
            if (!urlTemplate.contains("{value}")) reader.errors += "$prefix.urlTemplate 必须包含 {value} 占位符"
            checkUrlOrTemplate(reader, urlTemplate, "$prefix.urlTemplate", baseUrl)
        }
        val limit = reader.optInt(obj, "limit", prefix) ?: SourceListRule.DEFAULT_LIMIT
        if (limit !in 1..SourceListRule.MAX_LIMIT) {
            reader.errors += "$prefix.limit 需在 1~${SourceListRule.MAX_LIMIT} 之间"
        }
        val groups = listOfNotNull(urlGroup, titleGroup, coverGroup, authorGroup, groupGroup)
        val regex = regexStr?.let { reader.regex(it, "$prefix.regex", groups) }
        if (regexStr == null || regex == null || urlGroup == null || titleGroup == null) return null
        if (urlGroup < 1 || titleGroup < 1) return null
        return SourceListRule(
            regex = regexStr,
            urlGroup = urlGroup,
            titleGroup = titleGroup,
            coverGroup = coverGroup,
            authorGroup = authorGroup,
            groupGroup = groupGroup,
            reverse = reverse,
            urlTemplate = urlTemplate,
            limit = limit,
        )
    }

    private fun parsePages(reader: RuleReader, root: JsonObject, baseUrl: String?): SourcePagesRule? {
        val obj = reader.reqObj(root, "pages", "") ?: return null
        reader.checkKeys(obj, PAGES_KEYS, "pages")
        val images = reader.reqString(obj, "images", "pages")
        if (images != null && reader.regex(images, "pages.images", emptyList()) == null) return null
        val urlTemplate = reader.optString(obj, "urlTemplate", "pages")?.trim()?.takeIf { it.isNotEmpty() }
        if (urlTemplate != null) {
            if (!urlTemplate.contains("{value}")) reader.errors += "pages.urlTemplate 必须包含 {value} 占位符"
            checkUrlOrTemplate(reader, urlTemplate, "pages.urlTemplate", baseUrl)
        }
        val split = reader.optString(obj, "split", "pages")?.trim()?.takeIf { it.isNotEmpty() }
        if (split != null) {
            val compiled = runCatching { Regex(split) }.getOrNull()
            if (compiled == null) {
                reader.errors += "pages.split 不是有效的正则表达式"
            } else if (compiled.matches("")) {
                reader.errors += "pages.split 不能匹配空字符串"
            }
        }
        val downloadHeaders = reader.headers(obj, "downloadHeaders", "pages")
        val downloadReferer = reader.optString(obj, "downloadReferer", "pages")?.trim()?.takeIf { it.isNotEmpty() }
            ?: REFERER_CHAPTER
        if (downloadReferer !in KNOWN_REFERERS && !downloadReferer.contains("{") && !isAbsoluteHttpUrl(downloadReferer)) {
            reader.errors += "pages.downloadReferer 需为 chapter / detail / none，或包含 {chapterUrl} / {detailUrl} / {base} 的模板，或 http(s) 地址"
        }
        val pagination = if (obj["pagination"] == null || obj["pagination"] is JsonNull) null else parsePagination(reader, obj)
        val maxImages = reader.optInt(obj, "maxImages", "pages") ?: SourcePagesRule.DEFAULT_MAX_IMAGES
        if (maxImages !in 1..SourcePagesRule.MAX_IMAGES) {
            reader.errors += "pages.maxImages 需在 1~${SourcePagesRule.MAX_IMAGES} 之间"
        }
        if (images == null) return null
        return SourcePagesRule(
            imagesRegex = images,
            urlTemplate = urlTemplate,
            splitSeparator = split,
            downloadHeaders = downloadHeaders,
            downloadReferer = downloadReferer,
            pagination = pagination,
            maxImages = maxImages,
        )
    }

    private fun parsePagination(reader: RuleReader, pages: JsonObject): SourcePaginationRule? {
        val obj = reader.obj(pages, "pagination", "pages") ?: return null
        reader.checkKeys(obj, PAGINATION_KEYS, "pages.pagination")
        val url = reader.optString(obj, "url", "pages.pagination")?.trim()?.takeIf { it.isNotEmpty() }
        val next = reader.optString(obj, "nextRegex", "pages.pagination")?.trim()?.takeIf { it.isNotEmpty() }
        val maxPages = reader.optInt(obj, "maxPages", "pages.pagination") ?: SourcePaginationRule.DEFAULT_MAX_PAGES
        if (maxPages !in 2..SourcePaginationRule.MAX_PAGES) {
            reader.errors += "pages.pagination.maxPages 需在 2~${SourcePaginationRule.MAX_PAGES} 之间"
        }
        if ((url == null) == (next == null)) {
            reader.errors += "pages.pagination 需要且只能配置 url 或 nextRegex 其中一项"
            return null
        }
        if (url != null) {
            if (!url.contains("{page}")) reader.errors += "pages.pagination.url 必须包含 {page} 占位符"
            return SourcePaginationRule.Template(url, maxPages)
        }
        if (next != null) {
            reader.regex(next, "pages.pagination.nextRegex", emptyList())
            return SourcePaginationRule.NextLink(next, maxPages)
        }
        return null
    }

    private fun checkUrlOrTemplate(
        reader: RuleReader,
        value: String,
        field: String,
        baseUrl: String?,
        allowEntryUrl: Boolean = false,
    ) {
        if (value.any { it.isWhitespace() }) {
            reader.errors += "$field 不能包含空白字符"
            return
        }
        if (isAbsoluteHttpUrl(value)) return
        if (allowEntryUrl && (value.startsWith("{url}") || value.startsWith("{chapterUrl}"))) return
        if (value.contains('{')) {
            if (baseUrl == null) reader.errors += "$field 使用相对地址或模板，需要配置 baseUrl"
            return
        }
        if (baseUrl == null) {
            reader.errors += "$field 必须是 http:// 或 https:// 开头的地址，或配置 baseUrl 后使用相对路径"
        }
    }

    private fun isAbsoluteHttpUrl(value: String): Boolean {
        val lower = value.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        if (value.any { it.isWhitespace() }) return false
        val rest = value.substringAfter("://")
        return rest.isNotEmpty() && !rest.startsWith("/")
    }

    private val KNOWN_REFERERS = setOf(REFERER_CHAPTER, REFERER_DETAIL, REFERER_NONE)

    private enum class ListKind { ITEMS, CHAPTERS }

    private class RuleReader(val errors: MutableList<String>) {
        private fun field(prefix: String, key: String): String = if (prefix.isEmpty()) key else "$prefix.$key"

        fun checkKeys(obj: JsonObject, allowed: Set<String>, prefix: String) {
            for (key in obj.keys) {
                if (key !in allowed) errors += "未知字段：${field(prefix, key)}"
            }
        }

        fun obj(parent: JsonObject, key: String, prefix: String): JsonObject? {
            val el = parent[key] ?: return null
            if (el is JsonNull) return null
            val value = el as? JsonObject
            if (value == null) {
                errors += "${field(prefix, key)} 必须是 JSON 对象"
                return null
            }
            return value
        }

        fun reqObj(parent: JsonObject, key: String, prefix: String): JsonObject? {
            val el = parent[key]
            if (el == null || el is JsonNull) {
                errors += "${field(prefix, key)} 不能为空"
                return null
            }
            return obj(parent, key, prefix)
        }

        fun optString(parent: JsonObject, key: String, prefix: String): String? = rawString(parent, key, prefix)

        fun reqString(parent: JsonObject, key: String, prefix: String): String? {
            val el = parent[key]
            if (el == null || el is JsonNull) {
                errors += "${field(prefix, key)} 不能为空"
                return null
            }
            val value = rawString(parent, key, prefix) ?: return null
            val trimmed = value.trim()
            if (trimmed.isEmpty()) {
                errors += "${field(prefix, key)} 不能为空"
                return null
            }
            return trimmed
        }

        private fun rawString(parent: JsonObject, key: String, prefix: String): String? {
            val el = parent[key] ?: return null
            if (el is JsonNull) return null
            val primitive = el as? JsonPrimitive
            if (primitive == null || !primitive.isString) {
                errors += "${field(prefix, key)} 必须是字符串"
                return null
            }
            return primitive.content
        }

        fun optInt(parent: JsonObject, key: String, prefix: String): Int? {
            val el = parent[key] ?: return null
            if (el is JsonNull) return null
            val primitive = el as? JsonPrimitive
            if (primitive == null || primitive.isString) {
                errors += "${field(prefix, key)} 必须是整数"
                return null
            }
            val value = primitive.intOrNull
            if (value == null) {
                errors += "${field(prefix, key)} 必须是整数"
                return null
            }
            return value
        }

        fun reqInt(parent: JsonObject, key: String, prefix: String): Int? {
            val el = parent[key]
            if (el == null || el is JsonNull) {
                errors += "${field(prefix, key)} 必须提供整数"
                return null
            }
            return optInt(parent, key, prefix)
        }

        fun optBool(parent: JsonObject, key: String, prefix: String): Boolean? {
            val el = parent[key] ?: return null
            if (el is JsonNull) return null
            val primitive = el as? JsonPrimitive
            if (primitive == null || primitive.isString) {
                errors += "${field(prefix, key)} 必须是 true 或 false"
                return null
            }
            val value = primitive.booleanOrNull
            if (value == null) {
                errors += "${field(prefix, key)} 必须是 true 或 false"
                return null
            }
            return value
        }

        fun headers(parent: JsonObject, key: String, prefix: String): Map<String, String> {
            val el = parent[key] ?: return emptyMap()
            if (el is JsonNull) return emptyMap()
            val path = field(prefix, key)
            val headerObj = el as? JsonObject
            if (headerObj == null) {
                errors += "$path 必须是 JSON 对象（键为请求头名称，值为字符串）"
                return emptyMap()
            }
            if (headerObj.size > MAX_HEADER_COUNT) errors += "$path 最多 $MAX_HEADER_COUNT 项"
            val out = LinkedHashMap<String, String>()
            for ((name, valueEl) in headerObj) {
                val valuePath = "$path.$name"
                if (!HEADER_NAME_REGEX.matches(name)) {
                    errors += "$valuePath 不是合法的请求头名称"
                    continue
                }
                val primitive = valueEl as? JsonPrimitive
                if (primitive == null || primitive is JsonNull || !primitive.isString) {
                    errors += "$valuePath 必须是字符串"
                    continue
                }
                val value = primitive.content
                if (value.any { it == '\r' || it == '\n' }) {
                    errors += "$valuePath 不能包含换行"
                    continue
                }
                if (value.length > MAX_HEADER_VALUE) {
                    errors += "$valuePath 不能超过 $MAX_HEADER_VALUE 个字符"
                    continue
                }
                out[name] = value
            }
            return out
        }

        fun regex(pattern: String, path: String, groups: List<Int>): Regex? {
            if (pattern.length > MAX_REGEX_LENGTH) {
                errors += "$path 过长（上限 $MAX_REGEX_LENGTH 个字符）"
                return null
            }
            val compiled = runCatching { Regex(pattern) }.getOrNull()
            if (compiled == null) {
                errors += "$path 不是有效的正则表达式"
                return null
            }
            val groupCount = compiled.toPattern().matcher("").groupCount()
            for (group in groups) {
                if (group < 1) {
                    errors += "$path 的捕获组编号需从 1 开始"
                } else if (group > groupCount) {
                    errors += "$path 引用了第 $group 个捕获组，但正则只有 $groupCount 个分组"
                }
            }
            return compiled
        }
    }
}
