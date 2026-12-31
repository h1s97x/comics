package com.zenkit.comics.domain.source

import java.net.URI
import java.net.URLEncoder

/** 图源规则里的字符串工具：模板填充、URL 编码、HTML 实体反转义、相对地址解析与请求头合并。 */
object SourceTemplates {
    private val ENTITY_REGEX = Regex("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z]{2,10});")

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "hellip" to "…",
        "mdash" to "—",
        "ndash" to "–",
        "middot" to "·",
        "ldquo" to "“",
        "rdquo" to "”",
        "lsquo" to "‘",
        "rsquo" to "’",
        "laquo" to "«",
        "raquo" to "»",
        "times" to "×",
        "copy" to "©",
    )

    /** URL 编码：空格转为 %20（而不是 +），便于放进查询参数或路径。 */
    fun encodeQuery(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** 把 `{name}` 占位符替换为对应取值；未提供的占位符保持原样。 */
    fun fill(template: String, values: Map<String, String>): String {
        if (values.isEmpty() || !template.contains('{')) return template
        var out = template
        for ((key, value) in values) {
            out = out.replace("{$key}", value)
        }
        return out
    }

    /** 反转义常见 HTML 实体（命名实体与十进制 / 十六进制数字实体）；未知实体保持原样。 */
    fun htmlUnescape(text: String): String {
        if (!text.contains('&')) return text
        return ENTITY_REGEX.replace(text) { match ->
            val body = match.groupValues[1]
            when {
                body.startsWith("#x", ignoreCase = true) -> decodeCodePoint(body.substring(2).toIntOrNull(16)) ?: match.value
                body.startsWith("#") -> decodeCodePoint(body.substring(1).toIntOrNull()) ?: match.value
                else -> NAMED_ENTITIES[body.lowercase()] ?: match.value
            }
        }
    }

    private fun decodeCodePoint(codePoint: Int?): String? {
        if (codePoint == null || !Character.isValidCodePoint(codePoint)) return null
        if (codePoint in 0xD800..0xDFFF) return null
        return String(Character.toChars(codePoint))
    }

    /**
     * 把相对地址或协议相对地址按 base 解析为 http(s) 绝对地址。
     * 空白、javascript: / data: / mailto: 等非 http(s) 地址返回 null。
     */
    fun resolveUrl(base: String?, ref: String): String? {
        val raw = ref.trim()
        if (raw.isEmpty()) return null
        val lower = raw.lowercase()
        if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("mailto:") ||
            lower.startsWith("tel:") || lower.startsWith("about:") || lower.startsWith("blob:")
        ) {
            return null
        }
        val encodedRef = raw.replace(" ", "%20")
        val refUri = runCatching { URI(encodedRef) }.getOrNull() ?: return null
        val resolved = if (refUri.isAbsolute) {
            refUri
        } else {
            val baseText = base?.trim()?.takeIf { it.isNotEmpty() }?.replace(" ", "%20") ?: return null
            if (encodedRef.startsWith("?") || encodedRef.startsWith("#")) {
                // 仅含查询串或片段的相对引用：拼到基准地址上（URI.resolve 会误丢最后一段路径）
                val baseNoFragment = baseText.substringBefore('#')
                val combined = if (encodedRef.startsWith("?")) {
                    baseNoFragment.substringBefore('?') + encodedRef
                } else {
                    baseNoFragment + encodedRef
                }
                runCatching { URI(combined) }.getOrNull() ?: return null
            } else {
                val baseUri = runCatching { URI(baseText) }.getOrNull() ?: return null
                runCatching { baseUri.resolve(refUri) }.getOrNull() ?: return null
            }
        }
        val scheme = resolved.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        if (resolved.host.isNullOrEmpty()) return null
        return resolved.toASCIIString()
    }

    /** 合并多组请求头：后传入的覆盖先传入的同名项（名称不区分大小写），键名沿用后传入的写法。 */
    fun mergeHeaders(vararg maps: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (map in maps) {
            for ((name, value) in map) {
                val existing = out.keys.firstOrNull { it.equals(name, ignoreCase = true) }
                if (existing != null && existing != name) out.remove(existing)
                out[name] = value
            }
        }
        return out
    }

    /** 按名称（不区分大小写）取请求头值。 */
    fun headerValue(headers: Map<String, String>, name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
}
