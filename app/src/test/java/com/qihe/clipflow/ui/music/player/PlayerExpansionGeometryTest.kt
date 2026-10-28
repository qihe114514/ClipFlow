package com.qihe.clipflow.ui.music.player

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerExpansionGeometryTest {
    @Test
    fun midpointInterpolatesAllBoundsFromTheSameProgress() {
        val bounds = expansionBounds(Rect(0f, 100f, 100f, 200f), Rect(20f, 200f, 220f, 400f), 0.5f)
        assertEquals(Rect(10f, 150f, 160f, 300f), bounds)
    }

    @Test
    fun progressCannotMoveOutsideEndpoints() {
        val start = Rect(0f, 0f, 100f, 100f)
        assertEquals(start, expansionBounds(start, Rect(0f, 0f, 500f, 500f), -1f))
        assertEquals(Rect(0f, 0f, 500f, 500f), expansionBounds(start, Rect(0f, 0f, 500f, 500f), 2f))
    }

    @Test
    fun measuredFullCoverIsRestoredToUnscaledViewportCoordinates() {
        val measured = Rect(300f, 600f, 700f, 1_000f)
        assertEquals(
            Rect(500f, 900f, 1_500f, 1_700f),
            unscaledPlayerBounds(measured, 100f, 150f, 0.4f, 0.5f),
        )
    }
}
