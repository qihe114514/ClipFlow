package com.qihe.clipflow.ui.music.player

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerExpansionGeometryTest {
    @Test
    fun containerUsesIndependentWidthAndHeightCurves() {
        val bounds = playerContainerBounds(Rect(0f, 100f, 100f, 200f), Rect(20f, 200f, 220f, 400f), 0.5f)
        assertEquals(150f, bounds.height)
        assertEquals(225f, (bounds.top + bounds.bottom) / 2f)
        assertEquals(28.610088f, bounds.left, 0.0001f)
        assertEquals(141.38991f, bounds.right, 0.0001f)
    }

    @Test
    fun progressCannotMoveOutsideEndpoints() {
        val start = Rect(0f, 0f, 100f, 100f)
        assertEquals(start, playerContainerBounds(start, Rect(0f, 0f, 500f, 500f), -1f))
        assertEquals(Rect(0f, 0f, 500f, 500f), playerContainerBounds(start, Rect(0f, 0f, 500f, 500f), 2f))
    }

    @Test
    fun revealAlphaAndCornersFollowTheSameClampedProgress() {
        assertEquals(0f, playerRevealAlpha(-1f))
        assertEquals(0.12779823f, playerRevealAlpha(0.5f), 0.00001f)
        assertEquals(1f, playerRevealAlpha(2f))
        assertEquals(20.dp, playerCornerRadius(20.dp, 0f))
        assertEquals(10.dp, playerCornerRadius(20.dp, 0.5f))
        assertEquals(0.dp, playerCornerRadius(20.dp, 1f))
    }

    @Test
    fun coverMidpointMovesAndGrowsBetweenBothMeasuredCovers() {
        val bounds = playerArtworkBounds(
            Rect(16f, 900f, 58f, 942f),
            Rect(48f, 250f, 360f, 562f),
            0.5f,
        )
        assertEquals(177f, bounds.width, 0.0001f)
        assertEquals(177f, bounds.height, 0.0001f)
        assertEquals(568.4088f, (bounds.top + bounds.bottom) / 2f, 0.0001f)
        assertEquals(94.1577f, bounds.left, 0.0001f)
        assertEquals(94.1577f + bounds.width, bounds.right, 0.0001f)
    }
}
