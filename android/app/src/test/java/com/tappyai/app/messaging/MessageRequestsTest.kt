package com.tappyai.app.messaging

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.tappyai.app.messaging.data.ChatMessage
import com.tappyai.app.messaging.data.ChatParticipant
import com.tappyai.app.messaging.data.ChatPhotoPreparer
import com.tappyai.app.messaging.data.ChatThreadSummary
import com.tappyai.app.messaging.data.MessagePage
import com.tappyai.app.messaging.data.MessageRequest
import com.tappyai.app.messaging.data.MessageRequestDto
import com.tappyai.app.messaging.data.MessageUnread
import com.tappyai.app.messaging.data.MessagingRepository
import com.tappyai.app.messaging.data.ParticipantDto
import com.tappyai.app.messaging.data.PreparedPhoto
import com.tappyai.app.messaging.data.RequestComposer
import com.tappyai.app.messaging.data.RequestDirection
import com.tappyai.app.messaging.data.RequestReason
import com.tappyai.app.messaging.data.RequestsResponseDto
import com.tappyai.app.messaging.data.ThreadKind
import com.tappyai.app.messaging.data.UploadedMedia
import com.tappyai.app.messaging.data.afterSend
import com.tappyai.app.messaging.data.hasRequestDot
import com.tappyai.app.messaging.data.incomingRequests
import com.tappyai.app.messaging.data.reasonedApiCall
import com.tappyai.app.messaging.data.refusalReason
import com.tappyai.app.messaging.data.requestComposer
import com.tappyai.app.messaging.data.requestReason
import com.tappyai.app.messaging.data.showRequestTabs
import com.tappyai.app.messaging.data.toDomain
import com.tappyai.app.reviews.data.PickedImage
import com.tappyai.app.reviews.data.PickedImageReader
import com.tappyai.app.safety.SafetySession
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response

/**
 * "Tin nhan cho" (message requests) - `docs/api/MESSAGE-REQUESTS-CONTRACT.md`: the error mapping (403 request_limit / request_text_only, 429 request_daily_limit), the state of the
 * writing area, and the inbox classification. Pure functions first, then the conversation screen's logic against a fake repository.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MessageRequestsTest {

    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun thread(id: String, at: String) = ChatThreadSummary(
        id = id, kind = ThreadKind.Direct, title = null, lastMessageAt = at, lastMessage = null, unreadCount = 0,
        participants = listOf(ChatParticipant("me", "Tôi", null), ChatParticipant("u-$id", "Người $id", null)),
    )

    private fun request(id: String, direction: RequestDirection, remaining: Int = 3, at: String = "2026-11-28T01:00:00Z") =
        MessageRequest(thread(id, at), direction, remaining, at)

    // ── the server's named reasons ──

    @Test
    fun `the named reason is read from the error body and nothing else is trusted`() {
        assertEquals("request_limit", refusalReason("""{"error":"request_limit","message":"Bạn đã gửi đủ 3 tin."}"""))
        assertEquals("request_text_only", refusalReason("""{"error":"request_text_only"}"""))
        assertNull(refusalReason(null)); assertNull(refusalReason("")); assertNull(refusalReason("<html>502</html>"))
        assertNull(refusalReason("""{"message":"no error field"}""")); assertNull(refusalReason("""["request_limit"]"""))
    }

    @Test
    fun `a 403 or 429 keeps its named reason, any other failure keeps only the status`() = runTest(dispatcher) {
        fun failing(code: Int, body: String) = HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))
        val limit = reasonedApiCall<String> { throw failing(403, """{"error":"request_limit"}""") } as NetworkResult.Error
        assertEquals(403, (limit.error as NetworkError.Http).code); assertEquals(RequestReason.LIMIT, limit.error.requestReason())
        val daily = reasonedApiCall<String> { throw failing(429, """{"error":"request_daily_limit"}""") } as NetworkResult.Error
        assertEquals(RequestReason.DAILY_LIMIT, daily.error.requestReason())
        val notFound = reasonedApiCall<String> { throw failing(404, """{"error":"request_limit"}""") } as NetworkResult.Error
        assertNull("a 404 never carries a reason (no oracle)", notFound.error.requestReason())
        val unnamed = reasonedApiCall<String> { throw failing(403, """{"error":"consent_required"}""") } as NetworkResult.Error
        assertNull(unnamed.error.requestReason())
        assertEquals("ok", (reasonedApiCall { "ok" } as NetworkResult.Success).data)
        // Expectation changed (was: IOException always NoConnectivity): an IOException is "no connection" only when the PHONE is offline;
        // online it is ServerUnreachable. The probe is set explicitly so the test does not depend on a device.
        try {
            com.tappyai.core.network.NetworkAvailability.setProbe { false }
            assertTrue((reasonedApiCall<String> { throw java.io.IOException("x") } as NetworkResult.Error).error is NetworkError.NoConnectivity)
            com.tappyai.core.network.NetworkAvailability.setProbe { true }
            assertTrue((reasonedApiCall<String> { throw java.io.IOException("x") } as NetworkResult.Error).error is NetworkError.ServerUnreachable)
        } finally {
            com.tappyai.core.network.NetworkAvailability.setProbe { true }
        }
    }

    @Test
    fun `a refused send says the request sentence only for the two named 403 reasons`() {
        assertEquals(ThreadViewModel.ThreadFailure.SendRequestLimit, ThreadViewModel.sendFailureFor(403, RequestReason.LIMIT))
        assertEquals(ThreadViewModel.ThreadFailure.SendRequestTextOnly, ThreadViewModel.sendFailureFor(403, RequestReason.TEXT_ONLY))
        assertEquals("an unnamed 403 stays the generic failure", ThreadViewModel.ThreadFailure.Send, ThreadViewModel.sendFailureFor(403, null))
        assertEquals(ThreadViewModel.ThreadFailure.SendLocked, ThreadViewModel.sendFailureFor(404, null))
        assertEquals(ThreadViewModel.ThreadFailure.SendTooFast, ThreadViewModel.sendFailureFor(429, null))
        assertEquals(ThreadViewModel.ThreadFailure.Send, ThreadViewModel.sendFailureFor(500))
    }

    @Test
    fun `starting a conversation answers the daily limit with its own sentence only for the named 429`() {
        val daily = NetworkError.Http(429, RequestReason.DAILY_LIMIT)
        assertEquals("DAILY", MessagesViewModel.startErrorFor(daily, "GENERIC", "DAILY"))
        assertEquals("GENERIC", MessagesViewModel.startErrorFor(NetworkError.Http(429, "Too Many Requests"), "GENERIC", "DAILY"))
        assertEquals("GENERIC", MessagesViewModel.startErrorFor(NetworkError.Http(400, null), "GENERIC", "DAILY"))
        assertEquals("GENERIC", MessagesViewModel.startErrorFor(NetworkError.Timeout, "GENERIC", "DAILY"))
    }

    // ── the writing area ──

    @Test
    fun `the writing area - ordinary and incoming are open, an outgoing request is text only until its 3 are used`() {
        assertEquals(RequestComposer.Open, requestComposer(null))
        assertEquals(RequestComposer.Open, requestComposer(request("a", RequestDirection.Incoming, remaining = 0)))
        assertEquals(RequestComposer.TextOnly, requestComposer(request("a", RequestDirection.Outgoing, remaining = 3)))
        assertEquals(RequestComposer.TextOnly, requestComposer(request("a", RequestDirection.Outgoing, remaining = 1)))
        assertEquals(RequestComposer.Waiting, requestComposer(request("a", RequestDirection.Outgoing, remaining = 0)))
    }

    @Test
    fun `each message of mine in a request uses one of the 3 and never goes below 0`() {
        val sent = request("a", RequestDirection.Outgoing, remaining = 1)
        assertEquals(0, sent.afterSend().remaining)
        assertEquals(0, sent.afterSend().afterSend().remaining)
        assertEquals("a reply to an incoming request is not counted", 3, request("a", RequestDirection.Incoming).afterSend().remaining)
    }

    // ── the inbox ──

    @Test
    fun `the tab lists only the requests addressed to me, newest first, and the dot follows them`() {
        val all = listOf(
            request("old", RequestDirection.Incoming, at = "2026-11-20T00:00:00Z"),
            request("mine", RequestDirection.Outgoing, at = "2026-11-27T00:00:00Z"),
            request("new", RequestDirection.Incoming, at = "2026-11-26T00:00:00Z"),
        )
        assertEquals(listOf("new", "old"), incomingRequests(all).map { it.id })
        assertTrue(hasRequestDot(all))
        assertFalse("requests I sent give no dot", hasRequestDot(listOf(request("mine", RequestDirection.Outgoing))))
        assertFalse(hasRequestDot(emptyList()))
    }

    @Test
    fun `the tab strip appears only with something waiting or while its tab is open`() {
        assertFalse(showRequestTabs(0, false))
        assertTrue(showRequestTabs(2, false))
        assertTrue("an emptied tab stays until the reader leaves it", showRequestTabs(0, true))
    }

    @Test
    fun `the request list payload maps direction, remaining and the counterpart`() {
        val payload = """{"requests":[
            {"id":"t1","kind":"direct","lastMessageAt":"2026-11-28T01:00:00Z","lastMessage":{"body":"Chào","senderId":"u1","createdAt":"2026-11-28T01:00:00Z"},"unreadCount":1,
             "participants":[{"userId":"me","fullName":"Tôi"},{"userId":"u1","fullName":"Lan"}],"direction":"incoming","remaining":0,"startedAt":"2026-11-28T00:59:00Z","extra":1},
            {"id":"t2","direction":"outgoing","remaining":9,"startedAt":"2026-11-27T00:00:00Z"}]}"""
        val list = Json { ignoreUnknownKeys = true }.decodeFromString<RequestsResponseDto>(payload).requests.map { it.toDomain() }
        assertEquals(RequestDirection.Incoming, list[0].direction)
        assertEquals("Lan", list[0].thread.counterpart("me")?.fullName)
        assertEquals("Chào", list[0].thread.lastMessage?.body)
        assertEquals(RequestDirection.Outgoing, list[1].direction)
        assertEquals("a remaining above the 3-message ceiling is clamped", 3, list[1].remaining)
        assertEquals(ParticipantDto("u1", "Lan").userId, list[0].thread.participants[1].userId)
        assertEquals(RequestDirection.Incoming, MessageRequestDto(direction = "something-new").toDomain().direction)
    }

    // ── the conversation screen against a fake repository ──

    private class SentCall(val body: String, val media: UploadedMedia?)

    private class FakeRepo(var requests: List<MessageRequest> = emptyList(), var threads: List<ChatThreadSummary> = emptyList()) : MessagingRepository {
        val sent = mutableListOf<SentCall>()
        val uploads = mutableListOf<String>()
        val declined = mutableListOf<String>()
        var declineResult: NetworkResult<Unit> = NetworkResult.Success(Unit)
        /** Answers for the next sends, in order: status to named reason; empty = success. */
        val sendErrors = ArrayDeque<Pair<Int, String?>>()
        private var n = 0

        override suspend fun getThreads(): NetworkResult<List<ChatThreadSummary>> = NetworkResult.Success(threads)
        override suspend fun startDirect(userId: String): NetworkResult<String> = NetworkResult.Success("t1")
        override suspend fun startGroup(userIds: List<String>, title: String?): NetworkResult<String> = NetworkResult.Success("t1")
        override suspend fun getMessages(threadId: String, before: String?, beforeId: String?): NetworkResult<MessagePage> = NetworkResult.Success(MessagePage(emptyList(), false))
        override suspend fun sendMessage(threadId: String, body: String, clientId: String?, media: UploadedMedia?): NetworkResult<ChatMessage> {
            sent += SentCall(body, media)
            sendErrors.removeFirstOrNull()?.let { (code, reason) -> return NetworkResult.Error(NetworkError.Http(code, reason ?: "x")) }
            return NetworkResult.Success(ChatMessage("s${++n}", threadId, "me", body, "2026-11-28T02:0$n:00Z"))
        }
        override suspend fun uploadMedia(threadId: String, bytes: ByteArray, mimeType: String): NetworkResult<UploadedMedia> {
            uploads += mimeType
            return NetworkResult.Success(UploadedMedia("t1/me/1.webp", 8, 6))
        }
        override suspend fun markRead(threadId: String): NetworkResult<Unit> = NetworkResult.Success(Unit)
        override suspend fun getUnread(): NetworkResult<MessageUnread> = NetworkResult.Success(MessageUnread(0, 0))
        override suspend fun getRequests(): NetworkResult<List<MessageRequest>> = NetworkResult.Success(requests)
        override suspend fun declineRequest(threadId: String): NetworkResult<Unit> { declined += threadId; return declineResult }
    }

    private object Member : SafetySession {
        override fun userId() = "me"
        override fun isAnonymous() = false
    }

    private object NoLog : LoggerProvider {
        override fun d(tag: String, message: String) {}
        override fun i(tag: String, message: String) {}
        override fun w(tag: String, message: String, throwable: Throwable?) {}
        override fun e(tag: String, message: String, throwable: Throwable?) {}
    }

    private val uri: Uri = Uri.parse("content://media/external/images/1")

    private fun TestScope.vm(repo: FakeRepo): ThreadViewModel {
        val reader = object : PickedImageReader { override suspend fun read(uri: Uri): PickedImage? = PickedImage(ByteArray(10), "image/webp") }
        val preparer = object : ChatPhotoPreparer { override suspend fun prepare(bytes: ByteArray, mimeType: String?): PreparedPhoto? = PreparedPhoto(bytes, mimeType ?: "image/jpeg") }
        val model = ThreadViewModel(SavedStateHandle(mapOf("threadId" to "t1")), repo, Member, reader, preparer, NoLog)
        advanceUntilIdle()
        return model
    }

    @Test
    fun `an incoming request fills the header from the request list, stays open to write, and a reply accepts it`() = runTest(dispatcher) {
        val repo = FakeRepo(requests = listOf(request("t1", RequestDirection.Incoming)))
        val m = vm(repo)
        assertEquals("Người t1", m.thread?.title("me", "?"))
        assertTrue(m.isIncomingRequest); assertEquals(RequestComposer.Open, m.composer)
        m.onDraftChange("Chào bạn"); m.send(); advanceUntilIdle()
        assertEquals(1, repo.sent.size)
        assertFalse("the reply made it an ordinary conversation", m.isIncomingRequest); assertNull(m.request)
    }

    @Test
    fun `ignoring an incoming request asks the server once and leaves the screen, a 404 counts as gone`() = runTest(dispatcher) {
        val repo = FakeRepo(requests = listOf(request("t1", RequestDirection.Incoming)))
        val m = vm(repo)
        var left = 0
        m.decline { left++ }; advanceUntilIdle()
        assertEquals(listOf("t1"), repo.declined); assertEquals(1, left); assertNull(m.request)

        val again = FakeRepo(requests = listOf(request("t1", RequestDirection.Incoming))).also { it.declineResult = NetworkResult.Error(NetworkError.Http(404, "x")) }
        val m2 = vm(again)
        m2.decline { left++ }; advanceUntilIdle()
        assertEquals(2, left)

        val failing = FakeRepo(requests = listOf(request("t1", RequestDirection.Incoming))).also { it.declineResult = NetworkResult.Error(NetworkError.Timeout) }
        val m3 = vm(failing)
        m3.decline { left++ }; advanceUntilIdle()
        assertEquals("a failed ignore does not leave the screen", 2, left); assertTrue(m3.isIncomingRequest)
    }

    @Test
    fun `an ordinary conversation cannot be ignored`() = runTest(dispatcher) {
        val repo = FakeRepo()
        val m = vm(repo)
        m.decline { error("must not leave") }; advanceUntilIdle()
        assertTrue(repo.declined.isEmpty())
    }

    @Test
    fun `a request I sent is text only - no picture is uploaded - and each message uses one of the 3`() = runTest(dispatcher) {
        val repo = FakeRepo(requests = listOf(request("t1", RequestDirection.Outgoing, remaining = 2)))
        val m = vm(repo)
        assertEquals(RequestComposer.TextOnly, m.composer)
        m.pickPhoto(uri); advanceUntilIdle()
        assertTrue("no upload while the request is waiting", repo.uploads.isEmpty()); assertNull(m.photo)
        m.onDraftChange("một"); m.send(); advanceUntilIdle()
        assertEquals(1, m.request?.remaining)
        m.onDraftChange("hai"); m.send(); advanceUntilIdle()
        assertEquals(RequestComposer.Waiting, m.composer)
        val before = repo.sent.size
        m.onDraftChange("ba"); m.send(); advanceUntilIdle()
        assertEquals("the writing area is closed: nothing more is sent", before, repo.sent.size)
    }

    @Test
    fun `403 request_limit closes the writing area and says wait, 403 request_text_only drops the picture and says text only`() = runTest(dispatcher) {
        val repo = FakeRepo().also { it.sendErrors += (403 to RequestReason.LIMIT) }
        val m = vm(repo)
        m.onDraftChange("tin 4"); m.send(); advanceUntilIdle()
        assertEquals(ThreadViewModel.ThreadFailure.SendRequestLimit, m.failed)
        assertEquals(RequestComposer.Waiting, m.composer); assertFalse("not the neutral 404 lock", m.locked)
        assertEquals(R_REQUEST_LIMIT, failureTextRes(ThreadViewModel.ThreadFailure.SendRequestLimit))

        val repo2 = FakeRepo().also { it.sendErrors += (403 to RequestReason.TEXT_ONLY) }
        val m2 = vm(repo2)
        m2.onDraftChange("kèm ảnh"); m2.send(); advanceUntilIdle()
        assertEquals(ThreadViewModel.ThreadFailure.SendRequestTextOnly, m2.failed)
        assertEquals(RequestComposer.TextOnly, m2.composer); assertNull(m2.photo)
        assertEquals(R_REQUEST_TEXT_ONLY, failureTextRes(ThreadViewModel.ThreadFailure.SendRequestTextOnly))
    }

    @Test
    fun `a request I sent that leaves the list because they replied lifts every limit`() = runTest(dispatcher) {
        val repo = FakeRepo(requests = listOf(request("t1", RequestDirection.Outgoing, remaining = 0)))
        val m = vm(repo)
        assertEquals(RequestComposer.Waiting, m.composer)
        repo.requests = emptyList()
        m.poll(); advanceUntilIdle()
        assertEquals(RequestComposer.Open, m.composer)
    }

    private companion object {
        // Resource ids are compared through the screen's own mapping, so the test names the strings, not numbers.
        val R_REQUEST_LIMIT = com.tappyai.app.R.string.msg_v3_request_limit
        val R_REQUEST_TEXT_ONLY = com.tappyai.app.R.string.msg_v3_request_text_only
    }
}
