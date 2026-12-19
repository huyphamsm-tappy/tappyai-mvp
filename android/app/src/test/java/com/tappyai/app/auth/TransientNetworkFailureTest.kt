package com.tappyai.app.auth

import com.tappyai.features.auth.data.isTransientNetworkFailure
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A launch without a connection must keep the saved account session; only a real refusal may clear it. */
class TransientNetworkFailureTest {
    @Test
    fun `plain network errors are transient`() {
        assertTrue(isTransientNetworkFailure(UnknownHostException("no dns")))
        assertTrue(isTransientNetworkFailure(SocketTimeoutException("slow")))
        assertTrue(isTransientNetworkFailure(IOException("reset")))
    }

    @Test
    fun `a network error wrapped by the SDK is still transient`() {
        assertTrue(isTransientNetworkFailure(IllegalStateException("wrapped", UnknownHostException("no dns"))))
    }

    @Test
    fun `a server refusal is not transient`() {
        assertFalse(isTransientNetworkFailure(IllegalStateException("invalid_grant: refresh token revoked")))
        assertFalse(isTransientNetworkFailure(RuntimeException("401", IllegalArgumentException("bad token"))))
    }
}
