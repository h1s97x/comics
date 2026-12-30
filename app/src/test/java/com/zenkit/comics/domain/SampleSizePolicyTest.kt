package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SampleSizePolicyTest {
    @Test
    fun `landscape image on portrait screen keeps enough width`() {
        assertEquals(2, SampleSizePolicy.compute(4000, 3000, 1080, 2400))
    }

    @Test
    fun `portrait image on portrait screen is not downsampled below screen width`() {
        assertEquals(1, SampleSizePolicy.compute(2000, 3000, 1080, 2400))
    }

    @Test
    fun `width only constraint is used for scroll mode`() {
        assertEquals(1, SampleSizePolicy.compute(2000, 3000, 1080, 0))
        assertEquals(2, SampleSizePolicy.compute(4000, 3000, 1080, 0))
    }

    @Test
    fun `height only constraint is respected`() {
        assertEquals(2, SampleSizePolicy.compute(2000, 4000, 0, 1080))
    }

    @Test
    fun `huge images are capped by max pixels`() {
        val sample = SampleSizePolicy.compute(8000, 8000, 0, 0)

        assertEquals(4, sample)
        val pixels = (8000 / sample).toLong() * (8000 / sample).toLong()
        assertTrue(pixels <= SampleSizePolicy.DEFAULT_MAX_PIXELS)
    }

    @Test
    fun `max pixels can be overridden`() {
        assertEquals(1, SampleSizePolicy.compute(1000, 1000, 0, 0, maxPixels = 4_000_000))
        assertEquals(4, SampleSizePolicy.compute(1000, 1000, 0, 0, maxPixels = 100_000))
    }

    @Test
    fun `boundary pixels are kept`() {
        assertEquals(1, SampleSizePolicy.compute(1000, 8000, 1080, 0))
    }

    @Test
    fun `invalid sizes return one`() {
        assertEquals(1, SampleSizePolicy.compute(0, 0, 1080, 2400))
        assertEquals(1, SampleSizePolicy.compute(-1, 100, 1080, 2400))
    }

    @Test
    fun `sample size is always a power of two`() {
        listOf(
            intArrayOf(3000, 2000, 1080, 2400),
            intArrayOf(9000, 900, 720, 1280),
            intArrayOf(500, 5000, 1080, 0),
            intArrayOf(12000, 12000, 0, 0),
        ).forEach { (srcW, srcH, reqW, reqH) ->
            val sample = SampleSizePolicy.compute(srcW, srcH, reqW, reqH)
            assertTrue(sample > 0 && sample and (sample - 1) == 0, "sample=$sample")
        }
    }
}
