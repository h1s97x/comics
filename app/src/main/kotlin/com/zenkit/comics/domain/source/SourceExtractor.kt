package com.zenkit.comics.domain.source

/** 按规则从 HTML / 文本中用正则抽取列表、单值与图片地址（纯函数，不发起网络请求）。 */
object SourceExtractor {
    /** 列表抽取的中间结果（cover / author / group 已做实体反转义与裁剪，但未解析为绝对地址）。 */
    data class ListEntry(
        val url: String?,
        val title: String?,
        val cover: String?,
        val author: String?,
        val group: String?,
    )

    private val BLOCK_BREAK_REGEX = Regex("(?i)<br\\s*/?>|</p>|</div>")
    private val TAG_REGEX = Regex("<[^>]{0,400}>")
    private val SPACES_REGEX = Regex("[ \\t\\u00A0]+")
    private val MULTI_NEWLINE_REGEX = Regex("\\n\\s*\\n+")

    private fun compile(pattern: String?): Regex? {
        if (pattern == null) return null
        return runCatching { Regex(pattern) }.getOrNull()
    }

    private fun clean(raw: String?): String? {
        if (raw == null) return null
        return SourceTemplates.htmlUnescape(raw).trim()
    }

    private fun groupValue(match: MatchResult, group: Int?): String? {
        if (group == null) return null
        val groups = match.groups
        if (group < 0 || group >= groups.size) return null
        return clean(groups[group]?.value)
    }

    private fun firstValue(match: MatchResult): String? =
        if (match.groups.size > 1) clean(match.groups[1]?.value) else clean(match.value)

    /** 抽取列表条目：按 url / title / cover / author / group 捕获组取值并解析地址；按 limit 截断、按 reverse 反序。 */
    fun extractList(
        rule: SourceListRule,
        text: String,
        baseUrl: String?,
        templateBase: String? = baseUrl,
    ): List<ListEntry> {
        val regex = compile(rule.regex) ?: return emptyList()
        val entries = ArrayList<ListEntry>()
        for (match in regex.findAll(text)) {
            val rawUrl = groupValue(match, rule.urlGroup)?.takeIf { it.isNotEmpty() } ?: continue
            val candidate = rule.urlTemplate?.let {
                SourceTemplates.fill(it, mapOf("value" to rawUrl, "base" to templateBase.orEmpty()))
            } ?: rawUrl
            val url = SourceTemplates.resolveUrl(baseUrl, candidate) ?: continue
            val title = groupValue(match, rule.titleGroup)?.takeIf { it.isNotEmpty() } ?: url
            val cover = groupValue(match, rule.coverGroup)?.takeIf { it.isNotEmpty() }?.let { SourceTemplates.resolveUrl(baseUrl, it) }
            val author = groupValue(match, rule.authorGroup)?.takeIf { it.isNotEmpty() }
            val group = groupValue(match, rule.groupGroup)?.takeIf { it.isNotEmpty() }
            entries += ListEntry(url = url, title = title, cover = cover, author = author, group = group)
            if (entries.size >= rule.limit) break
        }
        return if (rule.reverse) entries.reversed() else entries
    }

    /** 抽取单个值：正则有捕获组时取第 1 组，否则取整个匹配。 */
    fun extractFirst(pattern: String?, text: String): String? {
        val regex = compile(pattern) ?: return null
        val match = regex.find(text) ?: return null
        return firstValue(match)?.takeIf { it.isNotEmpty() }
    }

    /** 抽取所有匹配值（去重、保序）。 */
    fun extractAll(pattern: String?, text: String, limit: Int = 100): List<String> {
        val regex = compile(pattern) ?: return emptyList()
        val out = ArrayList<String>()
        for (match in regex.findAll(text)) {
            val value = firstValue(match)?.takeIf { it.isNotEmpty() } ?: continue
            if (value !in out) out += value
            if (out.size >= limit) break
        }
        return out
    }

    /**
     * 抽取图片候选地址：正则有捕获组时取第 1 组；配置了 split 时再把每个值按分隔符正则拆开
     * （用于懒加载把多张图拼接在一个属性里的情况）；应用 URL 模板并裁剪空白；不超出 maxImages。
     */
    fun extractImageCandidates(
        rule: SourcePagesRule,
        text: String,
        baseUrl: String? = null,
        templateBase: String? = baseUrl,
    ): List<String> {
        val regex = compile(rule.imagesRegex) ?: return emptyList()
        val splitter = rule.splitSeparator?.let { compile(it) }
        val out = ArrayList<String>()
        for (match in regex.findAll(text)) {
            val raw = firstValue(match)?.takeIf { it.isNotEmpty() } ?: continue
            val parts = if (splitter != null) raw.split(splitter) else listOf(raw)
            for (part in parts) {
                val value = part.trim()
                if (value.isEmpty()) continue
                val candidate = rule.urlTemplate?.let {
                    SourceTemplates.fill(it, mapOf("value" to value, "base" to templateBase.orEmpty()))
                } ?: value
                out += candidate
                if (out.size >= rule.maxImages) return out
            }
        }
        return out
    }

    /** 把可能含 HTML 的文本转为纯文本：换行标签变空格，去标签、反转义、压缩空白。 */
    fun plainText(html: String): String {
        val withBreaks = BLOCK_BREAK_REGEX.replace(html, "\n")
        val withoutTags = TAG_REGEX.replace(withBreaks, "")
        val unescaped = SourceTemplates.htmlUnescape(withoutTags)
        val lines = unescaped.split('\n').map { line -> SPACES_REGEX.replace(line, " ").trim() }
        return MULTI_NEWLINE_REGEX.replace(lines.joinToString("\n"), "\n").trim()
    }
}
