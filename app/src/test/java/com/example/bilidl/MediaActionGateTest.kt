package com.example.bilidl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaActionGateTest {
    @Test
    fun blocksDuplicateActionForSameVideo() {
        val gate = MediaActionGate()
        assertTrue(gate.tryBegin(123L, "like"))
        assertFalse(gate.tryBegin(123L, "like"))
        assertTrue(gate.isInFlight(123L, "like"))
    }

    @Test
    fun differentVideosAndActionsRemainIndependent() {
        val gate = MediaActionGate()
        assertTrue(gate.tryBegin(123L, "like"))
        assertTrue(gate.tryBegin(123L, "coin"))
        assertTrue(gate.tryBegin(456L, "like"))
    }

    @Test
    fun finishingOneActionAllowsOnlyThatActionToRetry() {
        val gate = MediaActionGate()
        assertTrue(gate.tryBegin(123L, "like"))
        assertTrue(gate.tryBegin(123L, "coin"))
        gate.finish(123L, "like")
        assertFalse(gate.isInFlight(123L, "like"))
        assertTrue(gate.isInFlight(123L, "coin"))
        assertTrue(gate.tryBegin(123L, "like"))
    }

    @Test
    fun ignoresInvalidVideoAndActionKeys() {
        val gate = MediaActionGate()
        assertFalse(gate.tryBegin(0L, "like"))
        assertFalse(gate.tryBegin(-1L, "like"))
        assertFalse(gate.tryBegin(123L, " "))
    }
}
