package com.qihe.clipflow.ui.component

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidButtonDeformationTest {
    @Test
    fun horizontalDragStretchesWithoutShrinkingTheHorizontalAxis() {
        val result = liquidButtonDeformation(Offset(80f, 0f), 300f, 100f, 1f, 8f)
        assertTrue(result.scaleX > 1f)
        assertTrue(result.scaleY in 0.94f..1f)
    }

    @Test
    fun extremeAndReversedDragsStayBoundedAndContinuous() {
        val extreme = liquidButtonDeformation(Offset(100_000f, -100_000f), 300f, 100f, 1f, 8f)
        assertTrue(extreme.scaleX in 0.94f..1.16f)
        assertTrue(extreme.scaleY in 0.94f..1.16f)
        val beforeCenter = liquidButtonDeformation(Offset(-0.01f, 0f), 300f, 100f, 1f, 8f)
        val afterCenter = liquidButtonDeformation(Offset(0.01f, 0f), 300f, 100f, 1f, 8f)
        assertEquals(beforeCenter.scaleX, afterCenter.scaleX, 0.0001f)
        assertEquals(beforeCenter.scaleY, afterCenter.scaleY, 0.0001f)
    }

    @Test
    fun circularButtonsSupportBothStretchDirections() {
        val horizontal = liquidButtonDeformation(Offset(1_000f, 0f), 100f, 100f, 0f, 8f)
        val vertical = liquidButtonDeformation(Offset(0f, 1_000f), 100f, 100f, 0f, 8f)
        assertEquals(1.08f, horizontal.scaleX, 0.0001f)
        assertEquals(0.98f, horizontal.scaleY, 0.0001f)
        assertEquals(horizontal.scaleX, vertical.scaleY, 0.0001f)
        assertEquals(horizontal.scaleY, vertical.scaleX, 0.0001f)
    }

    @Test
    fun invalidGeometryCannotProduceInvalidScale() {
        val result = liquidButtonDeformation(Offset(100f, 100f), 0f, 0f, 1f, 8f)
        assertEquals(LiquidButtonDeformation(1f, 1f), result)
    }
}
