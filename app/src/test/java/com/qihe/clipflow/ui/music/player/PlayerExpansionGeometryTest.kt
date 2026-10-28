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
}
