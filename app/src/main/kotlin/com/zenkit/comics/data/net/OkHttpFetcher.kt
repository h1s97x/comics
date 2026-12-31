package com.zenkit.comics.data.net

import com.zenkit.comics.domain.source.HttpFetcher
import com.zenkit.comics.domain.source.HttpNetworkException
import com.zenkit.comics.domain.source.HttpRequest
import com.zenkit.comics.domain.source.HttpResponse
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 基于 OkHttp 的 [HttpFetcher] 实现。
 * 负责超时、跟随重定向、默认 User-Agent、响应大小上限与中文网络错误映射；
 * 非 2xx 状态码作为正常响应返回，由规则引擎按状态码给出提示与重试。
 */
class OkHttpFetcher(
    private val client: OkHttpClient = defaultClient(),
    private val defaultUserAgent: String = DEFAULT_USER_AGENT,
) : HttpFetcher {
    override suspend fun execute(request: HttpRequest): HttpResponse = suspendCancellableCoroutine { continuation ->
        val okRequest = try {
            buildRequest(request)
        } catch (e: IllegalArgumentException) {
            continuation.resumeWithException(
                HttpNetworkException("无效的请求地址：${request.url.take(120)}", e),
            )
            return@suspendCancellableCoroutine
        }
        val call = client.newCall(okRequest)
        continuation.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(mapError(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use { readResponse(it, request.maxBytes) } }
                    result.fold(
                        onSuccess = { if (continuation.isActive) continuation.resume(it) },
                        onFailure = { if (continuation.isActive) continuation.resumeWithException(mapError(it)) },
                    )
                }
            },
        )
    }

    private fun buildRequest(request: HttpRequest): Request {
        val builder = Request.Builder().url(request.url)
        var hasUserAgent = false
        var contentType: String? = null
        for ((name, value) in request.headers) {
            when {
                name.equals("User-Agent", ignoreCase = true) -> {
                    hasUserAgent = true
                    builder.header("User-Agent", value)
                }
                name.equals("Content-Type", ignoreCase = true) -> contentType = value
                else -> builder.header(name, value)
            }
        }
        if (!hasUserAgent) builder.header("User-Agent", defaultUserAgent)
        if (request.method.equals("POST", ignoreCase = true)) {
            val mediaType = (contentType ?: DEFAULT_POST_CONTENT_TYPE).toMediaTypeOrNull()
            builder.post((request.body ?: "").toRequestBody(mediaType))
        } else {
            builder.get()
        }
        return builder.build()
    }

    private fun readResponse(response: Response, maxBytes: Int): HttpResponse {
        val body = response.body
        val declared = body?.contentLength() ?: -1L
        if (declared > maxBytes) throw HttpNetworkException(tooLargeMessage(maxBytes))
        val bytes = if (body == null) {
            ByteArray(0)
        } else {
            body.byteStream().use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) throw HttpNetworkException(tooLargeMessage(maxBytes))
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        }
        return HttpResponse(
            code = response.code,
            body = bytes,
            contentType = response.header("Content-Type"),
            finalUrl = response.request.url.toString(),
        )
    }

    private fun tooLargeMessage(maxBytes: Int): String {
        val limitText = if (maxBytes >= 1024 * 1024) "${maxBytes / (1024 * 1024)}MB" else "${maxBytes / 1024}KB"
        return "服务器返回的内容过大（超过 $limitText）"
    }

    private fun mapError(error: Throwable): HttpNetworkException {
        if (error is HttpNetworkException) return error
        val message = when (error) {
            is UnknownHostException -> "无法连接网络：找不到服务器"
            is SocketTimeoutException -> "请求超时，请检查网络后重试"
            is ConnectException -> "无法连接服务器，请检查网络"
            is SSLException -> "安全连接失败：${error.message ?: "证书或加密协议不受支持"}"
            is IOException -> "网络请求失败：${error.message ?: error.javaClass.simpleName}"
            else -> "网络请求失败：${error.message ?: error.javaClass.simpleName}"
        }
        return HttpNetworkException(message, error)
    }

    companion object {
        const val DEFAULT_USER_AGENT = "ZenKitComics/0.0.3 (Android)"
        private const val DEFAULT_POST_CONTENT_TYPE = "application/x-www-form-urlencoded; charset=utf-8"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
