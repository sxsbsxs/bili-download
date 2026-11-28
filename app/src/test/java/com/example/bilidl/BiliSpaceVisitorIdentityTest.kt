package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliSpaceVisitorIdentityTest {
    @Test
    fun fallbackVisitorIdentityIsStableAndUsesBilibiliShape() {
        val first = BiliSpaceVisitorIdentity.getOrCreate()
        val second = BiliSpaceVisitorIdentity.getOrCreate()

        assertEquals(first, second)
        assertTrue(first.startsWith("XY"))
        assertEquals(37, first.length)
        assertEquals(first.uppercase(), first)
    }
}
