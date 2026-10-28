package com.qihe.clipflow.ui.music.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerFlingTest {
    @Test
    fun shortUpwardFlingExpandsInsteadOfSnappingBack() {
        assertTrue(shouldExpandPlayer(0.08f, -1_200f, wasExpanded = false))
    }

    @Test
    fun slowShortDragUsesDistanceThreshold() {
        assertFalse(shouldExpandPlayer(0.08f, -50f, wasExpanded = false))
    }

    @Test
    fun downwardFlingClosesEvenWhenMostlyExpanded() {
        assertFalse(shouldExpandPlayer(0.9f, 1_200f, wasExpanded = true))
    }

    @Test
    fun verySmallUpwardFlingStillExpands() {
        assertTrue(shouldExpandPlayer(0.01f, -900f, wasExpanded = false))
    }
}
