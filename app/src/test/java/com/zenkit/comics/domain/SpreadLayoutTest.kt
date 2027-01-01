package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpreadLayoutTest {
    private fun portrait() = PageSize(800, 1200)

    private fun wide() = PageSize(1600, 800)

    @Test
    fun `single mode gives one spread per page`() {
        val spreads = SpreadLayout.build(3, listOf(portrait(), portrait(), wide()), ReadingMode.SINGLE)

        assertEquals(listOf(Spread(listOf(0)), Spread(listOf(1)), Spread(listOf(2))), spreads)
    }

    @Test
    fun `scroll mode gives one spread per page`() {
        val spreads = SpreadLayout.build(2, listOf(portrait(), portrait()), ReadingMode.SCROLL)

        assertEquals(2, spreads.size)
    }

    @Test
    fun `empty input gives empty spreads`() {
        assertTrue(SpreadLayout.build(0, emptyList(), ReadingMode.DOUBLE).isEmpty())
        assertTrue(SpreadLayout.build(-1, emptyList(), ReadingMode.SINGLE).isEmpty())
    }

    @Test
    fun `double mode pairs portrait pages and keeps the odd tail alone`() {
        val sizes = List(5) { portrait() }

        val spreads = SpreadLayout.build(5, sizes, ReadingMode.DOUBLE)

        assertEquals(
            listOf(Spread(listOf(0, 1)), Spread(listOf(2, 3)), Spread(listOf(4))),
            spreads,
        )
    }

    @Test
    fun `wide page occupies a full row`() {
        val sizes = listOf(portrait(), wide(), portrait(), portrait())

        val spreads = SpreadLayout.build(4, sizes, ReadingMode.DOUBLE)

        assertEquals(
            listOf(Spread(listOf(0)), Spread(listOf(1)), Spread(listOf(2, 3))),
            spreads,
        )
    }

    @Test
    fun `missing sizes are treated as portrait`() {
        val spreads = SpreadLayout.build(4, listOf(null, null, null, null), ReadingMode.DOUBLE)

        assertEquals(listOf(Spread(listOf(0, 1)), Spread(listOf(2, 3))), spreads)
    }

    @Test
    fun `spread index of page is found or clamped`() {
        val spreads = listOf(Spread(listOf(0, 1)), Spread(listOf(2)), Spread(listOf(3, 4)))

        assertEquals(0, SpreadLayout.spreadIndexOfPage(spreads, 1))
        assertEquals(1, SpreadLayout.spreadIndexOfPage(spreads, 2))
        assertEquals(2, SpreadLayout.spreadIndexOfPage(spreads, 4))
        assertEquals(0, SpreadLayout.spreadIndexOfPage(spreads, -3))
        assertEquals(2, SpreadLayout.spreadIndexOfPage(spreads, 99))
        assertEquals(0, SpreadLayout.spreadIndexOfPage(emptyList(), 3))
    }

    @Test
    fun `display order reverses for right to left`() {
        val spread = Spread(listOf(4, 5))

        assertEquals(listOf(4, 5), SpreadLayout.displayOrder(spread, ReadingDirection.LTR))
        assertEquals(listOf(5, 4), SpreadLayout.displayOrder(spread, ReadingDirection.RTL))
    }

    @Test
    fun `wide page detection requires landscape aspect`() {
        assertTrue(wide().isWide)
        assertTrue(!portrait().isWide)
        assertTrue(!PageSize(0, 0).isWide)
    }

    @Test
    fun `wide page detection uses the 1_15 threshold`() {
        // 刚好达到阈值算宽图；略低于阈值的竖版页不算。
        assertTrue(PageSize(1150, 1000).isWide)
        assertTrue(!PageSize(1149, 1000).isWide)
        assertTrue(!PageSize(1000, 1000).isWide)
    }

    @Test
    fun `slightly wide spread page stays alone in double mode`() {
        val barelyWide = PageSize(1160, 1000)
        val sizes = listOf(portrait(), barelyWide, portrait(), portrait())

        val spreads = SpreadLayout.build(4, sizes, ReadingMode.DOUBLE)

        assertEquals(
            listOf(Spread(listOf(0)), Spread(listOf(1)), Spread(listOf(2, 3))),
            spreads,
        )
    }

    @Test
    fun `cover alone keeps the first page on its own spread`() {
        val sizes = List(5) { portrait() }

        val spreads = SpreadLayout.build(5, sizes, ReadingMode.DOUBLE, coverAlone = true)

        assertEquals(
            listOf(Spread(listOf(0)), Spread(listOf(1, 2)), Spread(listOf(3, 4))),
            spreads,
        )
    }

    @Test
    fun `cover alone still honours wide pages`() {
        val sizes = listOf(portrait(), wide(), portrait(), portrait())

        val spreads = SpreadLayout.build(4, sizes, ReadingMode.DOUBLE, coverAlone = true)

        assertEquals(
            listOf(Spread(listOf(0)), Spread(listOf(1)), Spread(listOf(2, 3))),
            spreads,
        )
    }

    @Test
    fun `cover alone is ignored for a single page and other modes`() {
        assertEquals(
            listOf(Spread(listOf(0))),
            SpreadLayout.build(1, listOf(portrait()), ReadingMode.DOUBLE, coverAlone = true),
        )
        assertEquals(
            listOf(Spread(listOf(0)), Spread(listOf(1)), Spread(listOf(2))),
            SpreadLayout.build(3, List(3) { portrait() }, ReadingMode.SINGLE, coverAlone = true),
        )
        assertEquals(
            listOf(Spread(listOf(0)), Spread(listOf(1))),
            SpreadLayout.build(2, List(2) { portrait() }, ReadingMode.SCROLL, coverAlone = true),
        )
    }
}
