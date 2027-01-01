package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CropDetectorTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val ink = 0xFF203040.toInt()

    /** 生成 width × height 的图，白底，在 [inner] 区域画墨色块。 */
    private fun frame(
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        bg: Int = white,
        fg: Int = ink,
    ): IntArray {
        val pixels = IntArray(width * height) { bg }
        for (y in top until bottom) {
            for (x in left until right) {
                pixels[y * width + x] = fg
            }
        }
        return pixels
    }

    @Test
    fun `crops uniform white margin around content`() {
        val width = 100
        val height = 200
        val pixels = frame(width, height, left = 10, top = 20, right = 90, bottom = 180)

        val rect = CropDetector.detect(pixels, width, height)

        assertNotNull(rect)
        assertEquals(10, rect.left)
        assertEquals(20, rect.top)
        assertEquals(90, rect.right)
        assertEquals(180, rect.bottom)
        assertEquals(80, rect.width)
        assertEquals(160, rect.height)
    }

    @Test
    fun `crops black border the same way`() {
        val width = 80
        val height = 100
        val pixels = frame(width, height, left = 5, top = 5, right = 75, bottom = 95, bg = black, fg = ink)

        val rect = CropDetector.detect(pixels, width, height)

        assertNotNull(rect)
        assertEquals(5, rect.left)
        assertEquals(5, rect.top)
        assertEquals(75, rect.right)
        assertEquals(95, rect.bottom)
    }

    @Test
    fun `near white noise within tolerance still counts as margin`() {
        val width = 60
        val height = 60
        val pixels = frame(width, height, left = 10, top = 10, right = 50, bottom = 50)
        pixels[0] = 0xFFF4F4F4.toInt()

        val rect = CropDetector.detect(pixels, width, height)

        assertNotNull(rect)
        assertEquals(10, rect.left)
    }

    @Test
    fun `returns null when there is nothing to crop`() {
        val width = 40
        val height = 40
        val pixels = frame(width, height, left = 0, top = 0, right = width, bottom = height)

        assertNull(CropDetector.detect(pixels, width, height))
    }

    @Test
    fun `returns null when corners differ`() {
        val width = 60
        val height = 60
        val pixels = frame(width, height, left = 10, top = 10, right = 50, bottom = 50)
        pixels[width - 1] = ink

        assertNull(CropDetector.detect(pixels, width, height))
    }

    @Test
    fun `rejects crops that would trim more than the max ratio`() {
        val width = 100
        val height = 100
        // 左右各留 10 但顶部留 60：远超 45% 上限，避免误裁。
        val pixels = frame(width, height, left = 10, top = 60, right = 90, bottom = 100)

        assertNull(CropDetector.detect(pixels, width, height))
    }

    @Test
    fun `all background image returns null`() {
        val pixels = IntArray(20 * 20) { white }

        assertNull(CropDetector.detect(pixels, 20, 20))
    }

    @Test
    fun `invalid dimensions return null`() {
        assertNull(CropDetector.detect(IntArray(0), 0, 10))
        assertNull(CropDetector.detect(IntArray(4) { white }, 10, 10))
    }

    @Test
    fun `similar compares channels with tolerance`() {
        assertTrue(CropDetector.similar(0xFF808080.toInt(), 0xFF888888.toInt(), 12))
        assertTrue(!CropDetector.similar(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 24))
        assertTrue(CropDetector.similar(0xFFFF0000.toInt(), 0xFFF81000.toInt(), 24))
    }

    @Test
    fun `sampling step only checks every Nth pixel`() {
        val width = 100
        val height = 100
        val pixels = frame(width, height, left = 0, top = 0, right = width, bottom = 100)
        // 第 1 列有一条墨线，但 step=4 的采样跳过它，不会被当成内容。
        for (y in 0 until height) pixels[y * width + 1] = ink

        val rect = CropDetector.detect(pixels, width, height, step = 4)

        assertNull(rect)
    }

    @Test
    fun `crop rect exposes helper properties`() {
        val rect = CropRect(left = 2, top = 3, right = 10, bottom = 20)

        assertEquals(8, rect.width)
        assertEquals(17, rect.height)
        assertTrue(!rect.isFullImage)
        assertTrue(CropRect(0, 0, 10, 20).isFullImage)
    }
}
