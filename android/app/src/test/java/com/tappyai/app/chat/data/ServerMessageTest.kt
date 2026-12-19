package com.tappyai.app.chat.data

import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.ServerErrorBody
import com.tappyai.core.network.safeApiCall
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * 02/12 web: three server refusals carry a sentence written for the person, and the app shows it as it is
 * (publishing a review with a foreign image/video URL: 400 `invalid_media`; public share moderation: 422 `content_blocked`,
 * 503 `moderation_unavailable`, 429 `moderation_locked`). These pin the reading of the body and the routing to the screen.
 */
class ServerMessageTest {

    private fun httpWith(code: Int, body: String): Nothing =
        throw HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    private suspend fun errorOf(code: Int, body: String): NetworkError.Http =
        ((safeApiCall<Unit> { httpWith(code, body) }) as NetworkResult.Error).error as NetworkError.Http

    @Test
    fun `the body's error and message are read, and a body that is not JSON gives nothing`() {
        assertEquals(ServerErrorBody("invalid_media", "Ảnh hoặc video của bài đăng không hợp lệ."), ServerErrorBody.parse("""{"error":"invalid_media","field":"photos","message":"Ảnh hoặc video của bài đăng không hợp lệ."}"""))
        assertEquals(ServerErrorBody(null, null), ServerErrorBody.parse("<html>502</html>"))
        assertEquals(ServerErrorBody(null, null), ServerErrorBody.parse(""))
        assertEquals(ServerErrorBody(null, null), ServerErrorBody.parse(null))
        assertEquals("a stack trace is not a sentence for the person", null, ServerErrorBody.parse("""{"error":"x","message":"${"a".repeat(400)}"}""").message)
    }

    @Test
    fun `safeApiCall keeps the server's words next to the status`() = runTest {
        val e = errorOf(422, """{"error":"content_blocked","message":"Nội dung này không thể chia sẻ công khai."}""")
        assertEquals(422, e.code)
        assertEquals("content_blocked", e.serverCode)
        assertEquals("Nội dung này không thể chia sẻ công khai.", e.serverMessage)
        assertNull(errorOf(500, "{}").serverMessage)
    }

    @Test
    fun `a moderation refusal of the public page reaches the screen with the server's sentence`() = runTest {
        for ((status, code) in listOf(422 to "content_blocked", 503 to "moderation_unavailable", 429 to "moderation_locked")) {
            val e = errorOf(status, """{"error":"$code","message":"Câu của máy chủ cho $code"}""")
            val outcome = ShareOutcome.fromNetwork<Unit>(NetworkResult.Error(e))
            assertEquals(ShareOutcome.Refused(code, "Câu của máy chủ cho $code"), outcome)
        }
    }

    @Test
    fun `the old outcomes still hold when the body has no moderation code`() = runTest {
        assertEquals(ShareOutcome.RateLimited, ShareOutcome.fromNetwork<Unit>(NetworkResult.Error(errorOf(429, """{"error":"daily_limit"}"""))))
        assertEquals(ShareOutcome.NotShareable, ShareOutcome.fromNetwork<Unit>(NetworkResult.Error(errorOf(422, "{}"))))
        // A moderation code without a sentence is not shown as an empty message: it falls back to the status.
        assertEquals(ShareOutcome.RateLimited, ShareOutcome.fromNetwork<Unit>(NetworkResult.Error(errorOf(429, """{"error":"moderation_locked"}"""))))
    }

    @Test
    fun `the reviews composer shows the server's sentence for invalid_media and the old text otherwise`() {
        val src = java.io.File("src/main/java/com/tappyai/app/reviews/data/ReviewErrorMessages.kt").readText()
        assertTrue(src.contains("error.serverMessage?.takeIf { error.serverCode == \"invalid_media\" }"))
        assertTrue("the old line stays as the fallback", src.contains("?: stringProvider.get(R.string.reviews_post_error_missing_fields)"))
    }
}
