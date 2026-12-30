package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class PageProgressTest {
    @Test
    fun `unread or empty comics report zero`() {
        assertEquals(0f, PageProgress.percent(null, 10))
        assertEquals(0f, PageProgress.percent(0, 0))
        assertEquals(0f, PageProgress.percent(3, -1))
    }

    @Test
    fun `first page is one page worth of progress`() {
        assertEquals(0.1f, PageProgress.percent(0, 10), 0.0001f)
    }

    @Test
    fun `last page is one hundred percent`() {
        assertEquals(1f, PageProgress.percent(9, 10))
    }

    @Test
    fun `out of range pages are clamped`() {
        assertEquals(1f, PageProgress.percent(20, 10))
        assertEquals(0.1f, PageProgress.percent(-5, 10), 0.0001f)
    }

    @Test
    fun `percent text truncates to whole percent`() {
        assertEquals("0%", PageProgress.percentText(0f))
        assertEquals("50%", PageProgress.percentText(0.5f))
        assertEquals("33%", PageProgress.percentText(0.339f))
        assertEquals("100%", PageProgress.percentText(1f))
        assertEquals("100%", PageProgress.percentText(1.7f))
        assertEquals("0%", PageProgress.percentText(-0.4f))
    }
}
