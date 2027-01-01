package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LayoutPolicyTest {
    @Test
    fun `shelf columns scale with available width`() {
        assertEquals(2, LayoutPolicy.shelfColumns(360f))
        assertEquals(2, LayoutPolicy.shelfColumns(599f))
        assertEquals(3, LayoutPolicy.shelfColumns(600f))
        assertEquals(3, LayoutPolicy.shelfColumns(839f))
        assertEquals(4, LayoutPolicy.shelfColumns(840f))
        assertEquals(4, LayoutPolicy.shelfColumns(1199f))
        assertEquals(5, LayoutPolicy.shelfColumns(1200f))
        assertEquals(5, LayoutPolicy.shelfColumns(1600f))
    }

    @Test
    fun `landscape uses width greater than height`() {
        assertTrue(LayoutPolicy.isLandscape(800f, 400f))
        assertFalse(LayoutPolicy.isLandscape(400f, 800f))
        assertFalse(LayoutPolicy.isLandscape(500f, 500f))
    }

    @Test
    fun `landscape single mode becomes double when enabled`() {
        assertEquals(ReadingMode.DOUBLE, LayoutPolicy.effectiveReadingMode(ReadingMode.SINGLE, true, true))
        assertEquals(ReadingMode.SINGLE, LayoutPolicy.effectiveReadingMode(ReadingMode.SINGLE, true, false))
        assertEquals(ReadingMode.SINGLE, LayoutPolicy.effectiveReadingMode(ReadingMode.SINGLE, false, true))
    }

    @Test
    fun `other modes are unaffected by landscape`() {
        assertEquals(ReadingMode.DOUBLE, LayoutPolicy.effectiveReadingMode(ReadingMode.DOUBLE, true, true))
        assertEquals(ReadingMode.DOUBLE, LayoutPolicy.effectiveReadingMode(ReadingMode.DOUBLE, false, true))
        assertEquals(ReadingMode.SCROLL, LayoutPolicy.effectiveReadingMode(ReadingMode.SCROLL, true, true))
        assertEquals(ReadingMode.SCROLL, LayoutPolicy.effectiveReadingMode(ReadingMode.SCROLL, false, true))
    }
}
