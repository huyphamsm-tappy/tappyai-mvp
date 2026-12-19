package com.tappyai.app

import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.moderationMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Web 02–03/12: the server's own sentence for a moderation refusal is shown on every write, ahead of the status-code copy. */
class ModerationMessageTest {

    @Test
    fun `the three moderation codes give the server's sentence, whatever the status`() {
        listOf("content_blocked" to 400, "moderation_locked" to 403, "moderation_unavailable" to 503).forEach { (code, status) ->
            assertEquals("Câu của server", NetworkError.Http(status, null, code, " Câu của server ").moderationMessage())
        }
    }

    @Test
    fun `other errors, an empty sentence or a non-HTTP failure give null so the usual copy is used`() {
        assertNull(NetworkError.Http(403, null, "creator_only", "x").moderationMessage())
        assertNull(NetworkError.Http(400, null, "content_blocked", null).moderationMessage())
        assertNull(NetworkError.Http(400, null, "content_blocked", "  ").moderationMessage())
        assertNull(NetworkError.Timeout.moderationMessage())
    }

    @Test
    fun `the group mapper shows the sentence on a 403 instead of creator only`() {
        val provider = object : com.tappyai.core.common.StringProvider {
            override fun get(resId: Int): String = "generic"
            override fun get(resId: Int, vararg args: Any): String = "generic"
        }
        val msg = com.tappyai.app.groupdining.data.GroupErrorMessages(provider)
            .toUserMessage(NetworkError.Http(403, null, "moderation_locked", "Tài khoản đang bị khóa đăng"), com.tappyai.app.groupdining.data.GroupAction.Suggest)
        assertEquals("Tài khoản đang bị khóa đăng", msg)
    }
}
