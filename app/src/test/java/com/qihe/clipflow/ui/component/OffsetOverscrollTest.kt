package com.qihe.clipflow.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OffsetOverscrollTest {
    @Test
    fun overscrollIsDampedBoundedAndSymmetric() {
        assertEquals(0f, dampedOverscrollOffset(0f, 1_000f))
        val small = dampedOverscrollOffset(100f, 1_000f)
        assertTrue(small > 0f && small < 100f)
        val extreme = dampedOverscrollOffset(100_000f, 1_000f)
        assertTrue(extreme <= 1_000f)
        assertEquals(-extreme, dampedOverscrollOffset(-100_000f, 1_000f))
        assertTrue(extreme > small)
        assertEquals(0f, dampedOverscrollOffset(100f, 0f))
    }
}
