package com.example.bilidl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentActionGateTest {
    @Test
    fun blocksDuplicateRequestsForTheSameComment() {
        val gate = CommentActionGate()

        assertTrue(gate.tryBegin(123L))
        assertFalse(gate.tryBegin(123L))
        assertTrue(gate.isInFlight(123L))
    }

    @Test
    fun allowsDifferentCommentsToBeProcessedIndependently() {
        val gate = CommentActionGate()

        assertTrue(gate.tryBegin(123L))
        assertTrue(gate.tryBegin(456L))
        assertTrue(gate.isInFlight(123L))
        assertTrue(gate.isInFlight(456L))
    }

    @Test
    fun finishingARequestAllowsRetry() {
        val gate = CommentActionGate()

        assertTrue(gate.tryBegin(123L))
        gate.finish(123L)

        assertFalse(gate.isInFlight(123L))
        assertTrue(gate.tryBegin(123L))
    }

    @Test
    fun ignoresInvalidCommentIds() {
        val gate = CommentActionGate()

        assertFalse(gate.tryBegin(0L))
        assertFalse(gate.tryBegin(-1L))
    }
}
