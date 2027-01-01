package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderSettingsTest {
    @Test
    fun `brightness is clamped to the supported range`() {
        assertEquals(ReaderSettings.MIN_BRIGHTNESS, ReaderSettings.clampBrightness(0f))
        assertEquals(ReaderSettings.MIN_BRIGHTNESS, ReaderSettings.clampBrightness(-1f))
        assertEquals(1f, ReaderSettings.clampBrightness(2f))
        assertEquals(0.6f, ReaderSettings.clampBrightness(0.6f))
    }

    @Test
    fun `new options keep conservative defaults`() {
        val settings = ReaderSettings()

        assertFalse(settings.doublePageCover)
        assertFalse(settings.volumeKeys)
        assertEquals(1f, settings.brightness)
        assertEquals(ReaderBackground.BLACK, settings.background)
        assertEquals(ReadingDirection.LTR, settings.direction)
        assertEquals(ReadingMode.SINGLE, settings.readingMode)
        assertTrue(settings.keepScreenOn)
        assertTrue(settings.webtoonGap)
        assertEquals(PageRotation.NONE, settings.pageRotation)
        assertFalse(settings.cropMargins)
        assertTrue(settings.landscapeDoublePage)
    }
}
