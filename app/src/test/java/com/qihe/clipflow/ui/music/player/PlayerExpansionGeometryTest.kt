package com.qihe.clipflow.ui.music.player

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import androidx.compose.ui.unit.dp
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
    fun revealAlphaAndCornersFollowTheSameClampedProgress() {
        assertEquals(0f, playerRevealAlpha(-1f))
        assertEquals(0.5f, playerRevealAlpha(0.5f))
        assertEquals(1f, playerRevealAlpha(2f))
        assertEquals(20.dp, playerCornerRadius(20.dp, 0f))
        assertEquals(10.dp, playerCornerRadius(20.dp, 0.5f))
        assertEquals(0.dp, playerCornerRadius(20.dp, 1f))
    }

    @Test
    fun coverMidpointMovesAndGrowsBetweenBothMeasuredCovers() {
        val bounds = expansionBounds(
            Rect(16f, 900f, 58f, 942f),
            Rect(48f, 250f, 360f, 562f),
            0.5f,
        )
        assertEquals(Rect(32f, 575f, 209f, 752f), bounds)
    }
}
