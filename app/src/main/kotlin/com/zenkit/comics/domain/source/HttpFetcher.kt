package com.zenkit.comics.domain.source

import java.io.IOException

/** 一次 HTTP 抓取请求（由规则引擎组装，不依赖具体 HTTP 客户端）。 */
data class HttpRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val maxBytes: Int = DEFAULT_MAX_BYTES,
) {
    companion object {
        const val DEFAULT_MAX_BYTES = 32 * 1024 * 1024
    }
}

/** 一次 HTTP 响应（含非 2xx 状态码）；`finalUrl` 为跟随重定向后的最终地址。 */
data class HttpResponse(
    val code: Int,
    val body: ByteArray,
    val contentType: String? = null,
    val finalUrl: String = "",
)

/** 网络层失败（已转换为面向用户的中文说明）；HTTP 非 2xx 状态码不抛此异常。 */
class HttpNetworkException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** 可替换的 HTTP 抓取接口，便于单测注入假实现。 */
interface HttpFetcher {
    /** 发起请求：任何 HTTP 响应（含 4xx / 5xx）都正常返回；连接 / 超时 / TLS 等失败抛 [HttpNetworkException]。 */
    suspend fun execute(request: HttpRequest): HttpResponse
}

/** HTTP 状态码与网络异常的中文提示。 */
object HttpStatusMessages {
    fun message(code: Int): String = when {
        code == 401 -> "需要登录或授权（HTTP 401），当前图源不支持登录"
        code == 403 -> "访问被拒绝（HTTP 403），可能需要配置 Referer 或请求头"
        code == 404 -> "内容不存在（HTTP 404）"
        code == 408 -> "请求超时（HTTP 408），请稍后重试"
        code == 429 -> "请求过于频繁（HTTP 429），请稍后再试"
        code in 500..599 -> "服务器错误（HTTP $code），请稍后再试"
        else -> "请求失败（HTTP $code）"
    }

    fun isRetryable(code: Int): Boolean = code == 408 || code == 429 || code in 500..599
}
