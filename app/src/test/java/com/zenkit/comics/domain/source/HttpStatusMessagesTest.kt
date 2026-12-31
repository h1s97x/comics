package com.zenkit.comics.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpStatusMessagesTest {
    @Test
    fun `known status codes have chinese messages`() {
        assertTrue(HttpStatusMessages.message(401).contains("需要登录"))
        assertTrue(HttpStatusMessages.message(403).contains("Referer"))
        assertTrue(HttpStatusMessages.message(404).contains("HTTP 404"))
        assertTrue(HttpStatusMessages.message(429).contains("HTTP 429"))
        assertTrue(HttpStatusMessages.message(503).contains("服务器错误"))
        assertEquals("请求失败（HTTP 418）", HttpStatusMessages.message(418))
    }

    @Test
    fun `retryable status codes cover rate limit timeout and server errors`() {
        assertTrue(HttpStatusMessages.isRetryable(408))
        assertTrue(HttpStatusMessages.isRetryable(429))
        assertTrue(HttpStatusMessages.isRetryable(500))
        assertTrue(HttpStatusMessages.isRetryable(503))
        assertFalse(HttpStatusMessages.isRetryable(400))
        assertFalse(HttpStatusMessages.isRetryable(404))
    }
}
