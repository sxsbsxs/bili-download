package com.sxsbsxs.bilivdl.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecialDanmakuMotionParserTest {
    @Test
    fun mapsBilibiliAdvancedJsonFieldIndexesCorrectly() {
        val motion = requireNotNull(
            SpecialDanmakuMotionParser.parseValues(
                listOf(
                    "0.1", "0.2", "0.25-1", "8", "测试弹幕", "35", "48",
                    "0.8", "0.9", "6000", "500", "true", "", "0",
                    "M0.1,0.2L0.5,0.8L0.8,0.9"
                )
            )
        )

        assertEquals("测试弹幕", motion.text)
        assertEquals(35f, motion.rotationZ, 0.001f)
        assertEquals(48f, motion.rotationY, 0.001f)
        assertTrue(motion.noStroke)
        assertTrue(motion.quadraticEaseOut)
        assertEquals(6000L, motion.translationDurationMs)
        assertEquals(500L, motion.delayMs)
        assertEquals(3, motion.pathPoints.size)
    }

    @Test
    fun parsesSvgMoveAndLineCommandsAndRejectsUnsupportedCommands() {
        val points = SpecialDanmakuMotionParser.parseSvgLinePath("M0,0L100,0 L100,200")
        assertEquals(
            listOf(
                DanmakuMotionPoint(0f, 0f),
                DanmakuMotionPoint(100f, 0f),
                DanmakuMotionPoint(100f, 200f)
            ),
            points
        )
        assertTrue(SpecialDanmakuMotionParser.parseSvgLinePath("M0,0C20,20 40,40").isEmpty())
        // Lowercase SVG l is relative; reject it instead of misreading it as an absolute L.
        assertTrue(SpecialDanmakuMotionParser.parseSvgLinePath("M0,0l100,100").isEmpty())
    }

    @Test
    fun interpolatesAcrossPolylineBySegmentDistance() {
        val motion = requireNotNull(
            SpecialDanmakuMotionParser.parseValues(
                listOf("0", "0", "1", "4", "path", "0", "0", "3", "4", "4000", "0",
                    "false", "", "1", "M0,0L3,0L3,4")
            )
        )
        // Segment lengths are 3 and 4; halfway through the total path is 0.5 units into segment 2.
        val point = SpecialDanmakuMotionParser.positionAt(motion, 0.5f)
        assertEquals(3f, point.x, 0.001f)
        assertEquals(0.5f, point.y, 0.001f)
    }

    @Test
    fun supportsLinearAndQuadraticEaseOut() {
        assertEquals(0.5f, SpecialDanmakuMotionParser.easedProgress(0.5f, false), 0.001f)
        assertEquals(0.75f, SpecialDanmakuMotionParser.easedProgress(0.5f, true), 0.001f)
        assertEquals(1f, SpecialDanmakuMotionParser.easedProgress(1.5f, true), 0.001f)
    }

    @Test
    fun malformedSpecialMotionDoesNotCrashOrCreateAnEmptyTextItem() {
        assertEquals(null, SpecialDanmakuMotionParser.parseValues(listOf("0", "0", "1", "4")))
        assertEquals(null, SpecialDanmakuMotionParser.parseValues(listOf("0", "0", "1", "4", "")))
    }

    @Test
    fun defaultsMissingOptionalFieldsToSimplePositionAnimation() {
        val motion = requireNotNull(
            SpecialDanmakuMotionParser.parseValues(listOf("0.1", "0.2", "1", "4", "text"))
        )
        assertEquals(0f, motion.rotationY, 0.001f)
        assertFalse(motion.noStroke)
        assertFalse(motion.quadraticEaseOut)
        assertTrue(motion.pathPoints.isEmpty())
    }
}
