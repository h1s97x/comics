package com.zenkit.comics.domain.source

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

/**
 * 图源规则引擎：按 [SourceRule] 与 [HttpFetcher] 完成搜索、详情与章节列表、章节图片列表的抓取与抽取。
 * 不依赖任何 Android API，网络层可注入假实现进行单测。
 */
class SourceEngine(
    private val fetcher: HttpFetcher,
    private val maxAttempts: Int = 2,
    private val retryDelayMs: Long = 300,
) {
    private data class FetchedText(val text: String, val finalUrl: String)

    /** 搜索：`{keyword}` 会做 URL 编码，`{page}` 为页码（从 1 开始）。返回去重后的结果列表。 */
    suspend fun search(rule: SourceRule, keyword: String, page: Int = 1): List<SourceSearchItem> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return emptyList()
        val pageText = page.coerceAtLeast(1).toString()
        val values = mapOf(
            "base" to rule.baseUrl.orEmpty(),
            "keyword" to SourceTemplates.encodeQuery(trimmed),
            "page" to pageText,
        )
        val url = resolveTemplate(rule, rule.search.url, values)
            ?: throw SourceRequestException("图源配置的搜索地址无效（search.url）")
        val body = rule.search.body?.let { SourceTemplates.fill(it, values) }
        val headers = buildHeaders(rule, rule.search.headers, values)
        val fetched = fetchText(rule, url, rule.search.method, headers, body)
        val base = fetched.finalUrl.ifBlank { url }
        val entries = SourceExtractor.extractList(rule.search.items, fetched.text, base, rule.baseUrl.orEmpty())
        val items = ArrayList<SourceSearchItem>()
        val seen = HashSet<String>()
        for (entry in entries) {
            val itemUrl = entry.url ?: continue
            val title = entry.title?.takeIf { it.isNotBlank() } ?: continue
            if (!seen.add(itemUrl)) continue
            items += SourceSearchItem(
                title = title,
                url = itemUrl,
                coverUrl = entry.cover,
                author = entry.author?.takeIf { it.isNotBlank() },
            )
            if (items.size >= rule.search.maxResults) break
        }
        return items
    }

    /** 抓取详情页并抽取元数据与章节列表；未配置的字段用 fallback 兜底。 */
    suspend fun detail(
        rule: SourceRule,
        url: String,
        fallbackTitle: String? = null,
        fallbackAuthor: String? = null,
        fallbackCover: String? = null,
    ): SourceComicDetail {
        val values = mapOf("base" to rule.baseUrl.orEmpty(), "url" to url)
        val detailUrl = rule.detail.urlTemplate?.let { template ->
            val filled = SourceTemplates.fill(template, values)
            SourceTemplates.resolveUrl(rule.baseUrl, filled) ?: url
        } ?: url
        val headers = buildHeaders(rule, rule.detail.headers, values)
        val fetched = fetchText(rule, detailUrl, "GET", headers, null)
        val base = fetched.finalUrl.ifBlank { detailUrl }
        val html = fetched.text
        val title = SourceExtractor.extractFirst(rule.detail.titleRegex, html)?.takeIf { it.isNotBlank() }
            ?: fallbackTitle?.takeIf { it.isNotBlank() }
            ?: "未命名"
        val author = SourceExtractor.extractFirst(rule.detail.authorRegex, html)?.takeIf { it.isNotBlank() }
            ?: fallbackAuthor?.takeIf { it.isNotBlank() }
        val cover = SourceExtractor.extractFirst(rule.detail.coverRegex, html)?.let { SourceTemplates.resolveUrl(base, it) }
            ?: fallbackCover
        val description = SourceExtractor.extractFirst(rule.detail.descriptionRegex, html)
            ?.takeIf { it.isNotBlank() }
            ?.let { SourceExtractor.plainText(it) }
            ?.takeIf { it.isNotBlank() }
        val tags = SourceExtractor.extractAll(rule.detail.tagsRegex, html)
        val chapters = ArrayList<SourceChapter>()
        val seen = HashSet<String>()
        for (entry in SourceExtractor.extractList(rule.chapters, html, base, rule.baseUrl.orEmpty())) {
            val chapterUrl = entry.url ?: continue
            if (!seen.add(chapterUrl)) continue
            chapters += SourceChapter(
                title = entry.title?.takeIf { it.isNotBlank() } ?: chapterUrl,
                url = chapterUrl,
                group = entry.group?.takeIf { it.isNotBlank() },
            )
        }
        return SourceComicDetail(
            title = title,
            author = author,
            coverUrl = cover,
            description = description,
            tags = tags,
            chapters = chapters,
        )
    }

    /**
     * 抓取章节页图片列表：支持单页、URL 模板分页（`{page}` 从 2 递增）与「下一页」链接分页；
     * 返回去重后的图片地址，每张图带上合并好的请求头（含按 downloadReferer 计算的 Referer）。
     */
    suspend fun pages(rule: SourceRule, chapterUrl: String, detailUrl: String? = null): List<SourceImage> {
        val templateValues = mapOf(
            "base" to rule.baseUrl.orEmpty(),
            "chapterUrl" to chapterUrl,
            "detailUrl" to detailUrl.orEmpty(),
        )
        val headers = buildHeaders(rule, emptyMap(), templateValues)
        val pagination = rule.pages.pagination
        val maxPages = pagination?.maxPages ?: 1
        val candidates = ArrayList<String>()
        val seen = HashSet<String>()
        val visited = HashSet<String>()
        var current: String? = chapterUrl
        var page = 1
        while (current != null && page <= maxPages && candidates.size < rule.pages.maxImages) {
            if (!visited.add(current)) break
            val fetched = fetchText(rule, current, "GET", headers, null)
            val base = fetched.finalUrl.ifBlank { current }
            val before = candidates.size
            for (candidate in SourceExtractor.extractImageCandidates(rule.pages, fetched.text, base, rule.baseUrl.orEmpty())) {
                val resolved = SourceTemplates.resolveUrl(base, candidate) ?: continue
                if (seen.add(resolved)) {
                    candidates += resolved
                    if (candidates.size >= rule.pages.maxImages) break
                }
            }
            val added = candidates.size - before
            page++
            current = when (val rulePagination = pagination) {
                null -> null
                is SourcePaginationRule.Template -> {
                    if (page <= rulePagination.maxPages && !(page > 2 && added == 0)) {
                        val values = templateValues + mapOf("page" to page.toString())
                        val filled = SourceTemplates.fill(rulePagination.urlTemplate, values)
                        SourceTemplates.resolveUrl(chapterUrl, filled) ?: SourceTemplates.resolveUrl(base, filled)
                    } else {
                        null
                    }
                }
                is SourcePaginationRule.NextLink -> {
                    if (page <= rulePagination.maxPages) {
                        nextLink(rulePagination.nextRegex, fetched.text)?.let { SourceTemplates.resolveUrl(base, it) }
                    } else {
                        null
                    }
                }
            }
        }
        val imageHeaders = buildImageHeaders(rule, templateValues)
        return candidates.map { SourceImage(url = it, headers = imageHeaders) }
    }

    /** 为封面地址组装请求头（沿用图源请求头与 Referer 配置）。 */
    fun coverImage(rule: SourceRule, detailUrl: String?, coverUrl: String): SourceImage {
        val values = mapOf(
            "base" to rule.baseUrl.orEmpty(),
            "chapterUrl" to detailUrl.orEmpty(),
            "detailUrl" to detailUrl.orEmpty(),
        )
        var headers = rule.headers.mapValues { (_, value) -> SourceTemplates.fill(value, values) }
        val referer = rule.referer?.let { SourceTemplates.fill(it, values) }?.takeIf { it.isNotBlank() }
            ?: detailUrl?.takeIf { it.isNotBlank() }
            ?: rule.baseUrl
        if (!referer.isNullOrBlank() && SourceTemplates.headerValue(headers, "Referer") == null) {
            headers = SourceTemplates.mergeHeaders(headers, mapOf("Referer" to referer))
        }
        return SourceImage(url = coverUrl, headers = headers)
    }

    private fun resolveTemplate(rule: SourceRule, template: String, values: Map<String, String>): String? {
        val filled = SourceTemplates.fill(template, values)
        return SourceTemplates.resolveUrl(rule.baseUrl, filled)
    }

    private fun buildHeaders(
        rule: SourceRule,
        extra: Map<String, String>,
        values: Map<String, String>,
    ): Map<String, String> {
        val templateValues = mapOf("base" to rule.baseUrl.orEmpty()) + values
        val merged = SourceTemplates.mergeHeaders(rule.headers, extra)
            .mapValues { (_, value) -> SourceTemplates.fill(value, templateValues) }
        val referer = rule.referer?.let { SourceTemplates.fill(it, templateValues) }?.takeIf { it.isNotBlank() }
        if (referer == null || SourceTemplates.headerValue(merged, "Referer") != null) return merged
        return SourceTemplates.mergeHeaders(merged, mapOf("Referer" to referer))
    }

    private fun buildImageHeaders(rule: SourceRule, values: Map<String, String>): Map<String, String> {
        val templateValues = mapOf("base" to rule.baseUrl.orEmpty()) + values
        var merged = SourceTemplates.mergeHeaders(rule.headers, rule.pages.downloadHeaders)
            .mapValues { (_, value) -> SourceTemplates.fill(value, templateValues) }
        val mode = rule.pages.downloadReferer
        val referer: String? = when (mode) {
            REFERER_NONE -> null
            REFERER_CHAPTER -> values["chapterUrl"]
            REFERER_DETAIL -> values["detailUrl"]?.takeIf { it.isNotBlank() } ?: values["chapterUrl"]
            else -> SourceTemplates.fill(mode, templateValues).takeIf { it.isNotBlank() }
        }
        if (referer.isNullOrBlank() || SourceTemplates.headerValue(merged, "Referer") != null) return merged
        merged = SourceTemplates.mergeHeaders(merged, mapOf("Referer" to referer))
        return merged
    }

    private fun nextLink(pattern: String, html: String): String? {
        val regex = runCatching { Regex(pattern) }.getOrNull() ?: return null
        val match = regex.find(html) ?: return null
        val raw = if (match.groups.size > 1) match.groups[1]?.value else match.value
        return SourceTemplates.htmlUnescape(raw.orEmpty()).trim().takeIf { it.isNotEmpty() }
    }

    private suspend fun fetchText(
        rule: SourceRule,
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
    ): FetchedText {
        val response = executeWithRetry(HttpRequest(url = url, method = method, headers = headers, body = body))
        val text = decodeBody(response.body, rule.charset)
        return FetchedText(text = text, finalUrl = response.finalUrl.ifBlank { url })
    }

    private suspend fun executeWithRetry(request: HttpRequest): HttpResponse {
        val attempts = maxAttempts.coerceAtLeast(1)
        var last: SourceRequestException? = null
        for (attempt in 1..attempts) {
            try {
                val response = fetcher.execute(request)
                if (response.code in 200..299) return response
                val error = SourceRequestException(
                    message = HttpStatusMessages.message(response.code),
                    retryable = HttpStatusMessages.isRetryable(response.code),
                )
                if (!error.retryable) throw error
                last = error
            } catch (e: CancellationException) {
                throw e
            } catch (e: SourceRequestException) {
                if (!e.retryable) throw e
                last = e
            } catch (e: HttpNetworkException) {
                last = SourceRequestException(e.message ?: "网络请求失败", retryable = true, cause = e)
            } catch (e: IOException) {
                last = SourceRequestException("网络请求失败：${e.message ?: "未知错误"}", retryable = true, cause = e)
            }
            if (attempt < attempts) delay(retryDelayMs * attempt)
        }
        throw last ?: SourceRequestException("网络请求失败")
    }

    private fun decodeBody(bytes: ByteArray, charsetName: String): String {
        val charset = runCatching { charset(charsetName) }.getOrDefault(Charsets.UTF_8)
        return String(bytes, charset)
    }
}
