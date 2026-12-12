package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveRangeConcurrencyTest {
    @Test
    fun startsWithThirtyTwoConnectionsAndUsesAdaptiveGrowth() {
        val controller = AdaptiveRangeConcurrency(64)
        assertEquals(32, controller.currentLimit())
        controller.onSuccess()
        assertEquals(40, controller.currentLimit())
        controller.onSuccess()
        assertEquals(48, controller.currentLimit())
        controller.onSuccess()
        assertEquals(56, controller.currentLimit())
        controller.onSuccess()
        assertEquals(64, controller.currentLimit())
    }

    @Test
    fun throttlingHalvesWorkersAndWaitsForEightCleanRangesBeforeGrowing() {
        val controller = AdaptiveRangeConcurrency(64)
        repeat(10) { controller.onSuccess() }
        assertEquals(64, controller.currentLimit())

        controller.onThrottle()
        assertEquals(32, controller.currentLimit())
        repeat(7) { controller.onSuccess() }
        assertEquals(32, controller.currentLimit())
        controller.onSuccess()
        assertEquals(32, controller.currentLimit())
        controller.onSuccess()
        assertEquals(40, controller.currentLimit())
    }

    @Test
    fun maximumIsClampedToSupportedLimit() {
        val controller = AdaptiveRangeConcurrency(1000)
        repeat(40) { controller.onSuccess() }
        assertEquals(256, controller.currentLimit())
    }
}
