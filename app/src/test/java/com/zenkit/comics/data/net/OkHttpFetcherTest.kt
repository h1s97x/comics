package com.zenkit.comics.data.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.zenkit.comics.domain.source.HttpNetworkException
import com.zenkit.comics.domain.source.HttpRequest
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OkHttpFetcherTest {
    private suspend fun withServer(handler: (HttpExchange) -> Unit, block: suspend (baseUrl: String) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            try {
                handler(exchange)
            } finally {
                exchange.close()
            }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}")
        } finally {
            server.stop(0)
        }
    }

    private fun respond(exchange: HttpExchange, code: Int, body: String, contentType: String = "text/html; charset=utf-8") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", contentType)
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.write(bytes)
    }

    @Test
    fun `get returns body headers and final url with default user agent`() = runBlocking {
        var seenAgent: String? = null
        var seenCustom: String? = null
        withServer(
            { exchange ->
                seenAgent = exchange.requestHeaders.getFirst("User-Agent")
                seenCustom = exchange.requestHeaders.getFirst("X-Token")
                respond(exchange, 200, "hello 漫画")
            },
        ) { base ->
            val response = OkHttpFetcher().execute(
                HttpRequest(url = "$base/page", headers = mapOf("X-Token" to "abc")),
            )
            assertEquals(200, response.code)
            assertEquals("hello 漫画", String(response.body, Charsets.UTF_8))
            assertTrue(response.contentType?.startsWith("text/html") == true)
            assertEquals("$base/page", response.finalUrl)
            assertEquals(OkHttpFetcher.DEFAULT_USER_AGENT, seenAgent)
            assertEquals("abc", seenCustom)
        }
    }

    @Test
    fun `custom user agent overrides default`() = runBlocking {
        var seenAgent: String? = null
        withServer(
            { exchange ->
                seenAgent = exchange.requestHeaders.getFirst("User-Agent")
                respond(exchange, 200, "ok")
            },
        ) { base ->
            OkHttpFetcher().execute(HttpRequest(url = "$base/", headers = mapOf("user-agent" to "Custom/1.0")))
            assertEquals("Custom/1.0", seenAgent)
        }
    }

    @Test
    fun `post sends form body and content type`() = runBlocking {
        var seenMethod: String? = null
        var seenType: String? = null
        var seenBody: String? = null
        withServer(
            { exchange ->
                seenMethod = exchange.requestMethod
                seenType = exchange.requestHeaders.getFirst("Content-Type")
                seenBody = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
                respond(exchange, 200, "posted")
            },
        ) { base ->
            val response = OkHttpFetcher().execute(
                HttpRequest(
                    url = "$base/search",
                    method = "POST",
                    headers = mapOf("Content-Type" to "application/x-www-form-urlencoded; charset=utf-8"),
                    body = "q=one%20piece&page=1",
                ),
            )
            assertEquals(200, response.code)
            assertEquals("POST", seenMethod)
            assertTrue(seenType?.startsWith("application/x-www-form-urlencoded") == true)
            assertEquals("q=one%20piece&page=1", seenBody)
        }
    }

    @Test
    fun `non 2xx status is returned as response`() = runBlocking {
        withServer({ exchange -> respond(exchange, 404, "not found") }) { base ->
            val response = OkHttpFetcher().execute(HttpRequest(url = "$base/missing"))
            assertEquals(404, response.code)
            assertEquals("not found", String(response.body, Charsets.UTF_8))
        }
    }

    @Test
    fun `redirects are followed and final url reflects target`() = runBlocking {
        withServer(
            { exchange ->
                if (exchange.requestURI.path == "/start") {
                    exchange.responseHeaders.add("Location", "/final")
                    exchange.sendResponseHeaders(302, -1)
                } else {
                    respond(exchange, 200, "arrived")
                }
            },
        ) { base ->
            val response = OkHttpFetcher().execute(HttpRequest(url = "$base/start"))
            assertEquals(200, response.code)
            assertEquals("arrived", String(response.body, Charsets.UTF_8))
            assertEquals("$base/final", response.finalUrl)
        }
    }

    @Test
    fun `response over max bytes fails with chinese message`() = runBlocking {
        withServer({ exchange -> respond(exchange, 200, "x".repeat(4096)) }) { base ->
            val error = assertFailsWith<HttpNetworkException> {
                OkHttpFetcher().execute(HttpRequest(url = "$base/", maxBytes = 1024))
            }
            assertTrue(error.message.orEmpty().contains("过大"))
        }
    }

    @Test
    fun `connection failure maps to chinese network exception`() = runBlocking {
        // 先占用一个端口再关闭，得到一个大概率拒绝连接的地址
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        server.stop(0)
        val error = assertFailsWith<HttpNetworkException> {
            OkHttpFetcher(
                OkHttpFetcher.defaultClient().newBuilder().connectTimeout(2, java.util.concurrent.TimeUnit.SECONDS).build(),
            ).execute(HttpRequest(url = "http://127.0.0.1:$port/"))
        }
        assertTrue(error.message.orEmpty().contains("连接") || error.message.orEmpty().contains("超时"))
    }

    @Test
    fun `invalid url maps to chinese network exception`() = runBlocking {
        val error = assertFailsWith<HttpNetworkException> {
            OkHttpFetcher().execute(HttpRequest(url = "not a url"))
        }
        assertTrue(error.message.orEmpty().contains("无效的请求地址"))
    }
}
