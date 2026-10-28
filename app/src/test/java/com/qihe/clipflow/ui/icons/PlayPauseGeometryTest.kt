package com.qihe.clipflow.ui.icons

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayPauseGeometryTest {
    @Test
    fun playIsAClosedTriangle() {
        assertEquals(listOf(
            IconStroke(Offset(6f, 3f), Offset(21f, 12f)),
            IconStroke(Offset(21f, 12f), Offset(6f, 21f)),
            IconStroke(Offset(6f, 21f), Offset(6f, 3f)),
        ), playPauseStrokes(0f))
    }

    @Test
    fun pauseIsTwoEqualVerticalStrokes() {
        assertEquals(listOf(
            IconStroke(Offset(7f, 3f), Offset(7f, 12f)),
            IconStroke(Offset(17f, 3f), Offset(17f, 21f)),
            IconStroke(Offset(7f, 21f), Offset(7f, 3f)),
        ), playPauseStrokes(1f))
    }
}
