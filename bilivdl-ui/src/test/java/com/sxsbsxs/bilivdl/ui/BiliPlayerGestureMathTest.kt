package com.sxsbsxs.bilivdl.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliPlayerGestureMathTest {
    @Test
    fun horizontalSwipeMapsToSeekAndClampsToMediaBounds() {
        assertEquals(60_000L, BiliPlayerGestureMath.seekTargetPosition(0L, 300_000L, 480f, 960))
        assertEquals(300_000L, BiliPlayerGestureMath.seekTargetPosition(295_000L, 300_000L, 960f, 960))
        assertEquals(0L, BiliPlayerGestureMath.seekTargetPosition(5_000L, 300_000L, -960f, 960))
    }

    @Test
    fun verticalSwipeAdjustsNormalizedValueAndClamps() {
        assertEquals(0.75f, BiliPlayerGestureMath.adjustedLevel(0.5f, -50f, 200), 0.0001f)
        assertEquals(0.25f, BiliPlayerGestureMath.adjustedLevel(0.5f, 50f, 200), 0.0001f)
        assertEquals(1f, BiliPlayerGestureMath.adjustedLevel(0.9f, -500f, 200), 0.0001f)
        assertEquals(0f, BiliPlayerGestureMath.adjustedLevel(0.1f, 500f, 200), 0.0001f)
    }

    @Test
    fun invalidDimensionsDoNotCreateInvalidTargets() {
        assertEquals(12_000L, BiliPlayerGestureMath.seekTargetPosition(12_000L, 0L, 100f, 0))
        assertEquals(0.5f, BiliPlayerGestureMath.adjustedLevel(0.5f, -100f, 0), 0.0001f)
    }
}
