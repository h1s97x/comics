package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageRotationTest {
    @Test
    fun `degrees match labels`() {
        assertEquals(0, PageRotation.NONE.degrees)
        assertEquals(90, PageRotation.CLOCKWISE_90.degrees)
        assertEquals(180, PageRotation.ROTATE_180.degrees)
        assertEquals(270, PageRotation.COUNTERCLOCKWISE_90.degrees)
    }

    @Test
    fun `next cycles through all rotations`() {
        var rotation = PageRotation.NONE
        rotation = rotation.next()
        assertEquals(PageRotation.CLOCKWISE_90, rotation)
        rotation = rotation.next()
        assertEquals(PageRotation.ROTATE_180, rotation)
        rotation = rotation.next()
        assertEquals(PageRotation.COUNTERCLOCKWISE_90, rotation)
        rotation = rotation.next()
        assertEquals(PageRotation.NONE, rotation)
    }

    @Test
    fun `only quarter turns swap axes`() {
        assertFalse(PageRotation.NONE.swapsAxes)
        assertTrue(PageRotation.CLOCKWISE_90.swapsAxes)
        assertFalse(PageRotation.ROTATE_180.swapsAxes)
        assertTrue(PageRotation.COUNTERCLOCKWISE_90.swapsAxes)
    }
}
