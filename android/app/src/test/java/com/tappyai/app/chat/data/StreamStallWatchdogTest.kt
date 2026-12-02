package com.tappyai.app.chat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException

/** iOS `StreamWatchdog`: 25 s of silence after the first words ends the stream as cut, not the 130 s read timeout. */
class StreamStallWatchdogTest {
    @Test
    fun `25 seconds after the first words, a timeout is a stall`() {
        assertEquals(25L, STALL_AFTER_TEXT_SECONDS)
        assertTrue(isStreamStall(SocketTimeoutException("timeout"), sawText = true))
    }

    @Test
    fun `before the first words or for another error it is not a stall`() {
        assertFalse(isStreamStall(SocketTimeoutException("timeout"), sawText = false))
        assertFalse(isStreamStall(IOException("reset"), sawText = true))
    }

    @Test
    fun `the repository tightens the read timeout at the first text frame and shows a stall as cut`() {
        val src = File("src/main/java/com/tappyai/app/chat/data/RealChatRepository.kt").readText()
        assertTrue(src.contains("source.timeout().timeout(STALL_AFTER_TEXT_SECONDS, TimeUnit.SECONDS)"))
        assertTrue(src.contains("isStreamStall(e, sawText)"))
        assertTrue(src.contains("trySend(ChatStreamEvent.Cut)"))
    }
}
