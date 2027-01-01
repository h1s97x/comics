package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PreloadWindowTest {
    @Test
    fun `neighbors looks ahead then behind and clamps to bounds`() {
        assertEquals(listOf(4, 5, 6, 2), PreloadWindow.neighbors(current = 3, pageCount = 10))
        assertEquals(listOf(1), PreloadWindow.neighbors(current = 0, pageCount = 2))
        assertEquals(listOf(2, 3, 4, 0), PreloadWindow.neighbors(current = 1, pageCount = 5))
        assertEquals(listOf(3), PreloadWindow.neighbors(current = 4, pageCount = 5))
    }

    @Test
    fun `neighbors handles invalid input and custom window sizes`() {
        assertTrue(PreloadWindow.neighbors(current = 0, pageCount = 0).isEmpty())
        assertTrue(PreloadWindow.neighbors(current = -1, pageCount = 5).isEmpty())
        assertTrue(PreloadWindow.neighbors(current = 5, pageCount = 5).isEmpty())
        assertTrue(PreloadWindow.neighbors(current = 0, pageCount = 1, ahead = 3, behind = 1).isEmpty())
        assertEquals(listOf(0), PreloadWindow.neighbors(current = 1, pageCount = 3, ahead = 0, behind = 2))
    }

    @Test
    fun `for spreads marks double page spreads as half width`() {
        val spreads = listOf(
            Spread(listOf(0)),
            Spread(listOf(1, 2)),
            Spread(listOf(3)),
            Spread(listOf(4, 5)),
            Spread(listOf(6)),
        )

        val targets = PreloadWindow.forSpreads(spreads, currentSpread = 0, ahead = 3, behind = 1)

        assertEquals(
            listOf(
                PreloadTarget(1, halfWidth = true),
                PreloadTarget(2, halfWidth = true),
                PreloadTarget(3, halfWidth = false),
                PreloadTarget(4, halfWidth = true),
                PreloadTarget(5, halfWidth = true),
            ),
            targets,
        )
    }

    @Test
    fun `for spreads includes previous spread behind the current one`() {
        val spreads = listOf(Spread(listOf(0)), Spread(listOf(1)), Spread(listOf(2)), Spread(listOf(3)))

        val targets = PreloadWindow.forSpreads(spreads, currentSpread = 2, ahead = 1, behind = 1)

        assertEquals(listOf(PreloadTarget(3, false), PreloadTarget(1, false)), targets)
    }

    @Test
    fun `for spreads tolerates empty and out of range input`() {
        assertTrue(PreloadWindow.forSpreads(emptyList(), currentSpread = 0).isEmpty())
        assertEquals(
            listOf(PreloadTarget(0, false)),
            PreloadWindow.forSpreads(listOf(Spread(listOf(0)), Spread(listOf(1))), currentSpread = 99),
        )
        assertTrue(PreloadWindow.forSpreads(listOf(Spread(listOf(0))), currentSpread = -5).isEmpty())
    }

    @Test
    fun `scroll targets are full width pages around current`() {
        assertEquals(
            listOf(
                PreloadTarget(1, false),
                PreloadTarget(2, false),
                PreloadTarget(3, false),
            ),
            PreloadWindow.scrollTargets(current = 0, pageCount = 4),
        )
        assertEquals(
            listOf(PreloadTarget(2, false)),
            PreloadWindow.scrollTargets(current = 3, pageCount = 4, ahead = 3, behind = 1),
        )
        assertTrue(PreloadWindow.scrollTargets(current = 0, pageCount = 1).isEmpty())
    }
}
