package com.example.bilidl

import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliSessionPolicyTest {
    @Test
    fun onlyConfirmedSessionRejectionClearsSavedCredentials() {
        assertTrue(isConfirmedBiliSessionExpired(BiliSessionExpiredException("expired")))
        assertTrue(isConfirmedBiliSessionExpired(IOException("wrapped", BiliSessionExpiredException("expired"))))
        assertFalse(isConfirmedBiliSessionExpired(IOException("temporary API error")))
        assertFalse(isConfirmedBiliSessionExpired(SocketTimeoutException("timed out")))
    }
}
