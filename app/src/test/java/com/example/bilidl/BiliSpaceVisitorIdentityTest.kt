package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliSpaceVisitorIdentityTest {

    @Test
    fun usesAnExistingPersistedVisitorIdWithoutReplacingIt() {
        val saved = "XY12345678901234567890123456789012345"
        var writes = 0

        val actual = BiliSpaceVisitorIdentity.getOrCreate(
            loadSaved = { saved },
            save = { writes++ }
        )

        assertEquals(saved, actual)
        assertEquals(0, writes)
    }

    @Test
    fun savesANewVisitorIdWhenNoPersistedValueExists() {
        var persisted: String? = null
        val first = BiliSpaceVisitorIdentity.getOrCreate(
            loadSaved = { persisted },
            save = { persisted = it }
        )

        assertEquals(first, persisted)
        assertTrue(first.startsWith("XY"))
        assertEquals(37, first.length)
        assertEquals(first, BiliSpaceVisitorIdentity.getOrCreate(
            loadSaved = { persisted },
            save = { persisted = it }
        ))
    }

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
