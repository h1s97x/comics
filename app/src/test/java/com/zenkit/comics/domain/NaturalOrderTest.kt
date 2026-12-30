package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NaturalOrderTest {
    @Test
    fun `page2 sorts before page10`() {
        val sorted = listOf("page10.jpg", "page2.jpg", "page1.jpg").sortedWith(NaturalOrder)

        assertEquals(listOf("page1.jpg", "page2.jpg", "page10.jpg"), sorted)
    }

    @Test
    fun `digit runs compare by value not by text`() {
        assertTrue(NaturalOrder.compare("ch9", "ch10") < 0)
        assertTrue(NaturalOrder.compare("ch100", "ch20") > 0)
        assertTrue(NaturalOrder.compare("第2话", "第10话") < 0)
    }

    @Test
    fun `leading zeros do not change numeric order`() {
        val sorted = listOf("page010.jpg", "page2.jpg", "page001.jpg").sortedWith(NaturalOrder)

        assertEquals(listOf("page001.jpg", "page2.jpg", "page010.jpg"), sorted)
    }

    @Test
    fun `letters compare case insensitively`() {
        val sorted = listOf("b.jpg", "A.jpg", "a.jpg").sortedWith(NaturalOrder)

        assertEquals(listOf("A.jpg", "a.jpg", "b.jpg"), sorted)
    }

    @Test
    fun `prefix sorts before longer string`() {
        assertTrue(NaturalOrder.compare("page", "page1") < 0)
        assertTrue(NaturalOrder.compare("page1", "page") > 0)
    }

    @Test
    fun `comparator is consistent for equal strings`() {
        assertEquals(0, NaturalOrder.compare("same.jpg", "same.jpg"))
        assertEquals(-NaturalOrder.compare("a2", "a10"), NaturalOrder.compare("a10", "a2"))
    }

    @Test
    fun `mixed names sort stably`() {
        val sorted = listOf(
            "vol2/page10.jpg",
            "vol10/page1.jpg",
            "vol2/page2.jpg",
            "vol1/page9.jpg",
        ).sortedWith(NaturalOrder)

        assertEquals(
            listOf("vol1/page9.jpg", "vol2/page2.jpg", "vol2/page10.jpg", "vol10/page1.jpg"),
            sorted,
        )
    }
}
