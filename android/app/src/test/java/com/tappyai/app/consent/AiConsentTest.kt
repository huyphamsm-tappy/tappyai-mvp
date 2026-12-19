package com.tappyai.app.consent

import com.tappyai.app.chat.data.ChatErrorDto
import com.tappyai.app.chat.data.ChatException
import com.tappyai.app.chat.data.chatErrorFor
import com.tappyai.core.common.StringProvider
import com.tappyai.core.network.AccountRequiredInterceptor
import com.tappyai.core.network.NetworkError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The AI data consent contract (web `POST /api/ai-consent`, `ai_consent_required`) as pure rules, plus the vi/en string set. */
class AiConsentTest {

    private val strings = object : StringProvider {
        override fun get(resId: Int): String = "res:$resId"
        override fun get(resId: Int, vararg args: Any): String = "res:$resId"
    }

    // ── the contract ────────────────────────────────────────────────────────────────────────────────────────────────────────
    @Test fun `the version is the web and iOS disclosure version`() {
        // web AI_DATA_CONSENT_VERSION = 2 = iOS AIDataConsent.currentVersion; the route answers 400 to any other number
        assertEquals(2, AI_CONSENT_VERSION)
    }

    @Test fun `the body is exactly what the route reads`() {
        assertEquals("""{"granted":true,"version":2}""", aiConsentBody(granted = true, withdrawing = false))
        assertEquals("""{"granted":false,"version":2,"decision":"refused"}""", aiConsentBody(granted = false, withdrawing = false))
        assertEquals("""{"granted":false,"version":2,"decision":"withdrawn"}""", aiConsentBody(granted = false, withdrawing = true))
        // the "asked" heartbeat (granted: null) is iOS use only and would gate a web-only account: it is never built here
        assertFalse(aiConsentBody(true, false).contains("null"))
        assertFalse(aiConsentBody(false, false).contains("null"))
    }

    @Test fun `a yes is never a withdrawal and the stored decision words are the server's`() {
        assertEquals("agreed", decisionFor(granted = true, withdrawing = true))
        assertEquals("refused", decisionFor(granted = false, withdrawing = false))
        assertEquals("withdrawn", decisionFor(granted = false, withdrawing = true))
    }

    // ── what the 403 means ─────────────────────────────────────────────────────────────────────────────────────────────────
    @Test fun `ai_consent_required is recognised by status and code together`() {
        assertTrue(isAiConsentRequired(403, "ai_consent_required"))
        assertFalse(isAiConsentRequired(401, "ai_consent_required"))
        assertFalse(isAiConsentRequired(403, "age_ineligible"))
        assertFalse(isAiConsentRequired(403, null))
        assertFalse(isAiConsentRequired(500, "ai_consent_required"))
    }

    @Test fun `errorCodeOf reads the error field and nothing else`() {
        assertEquals("ai_consent_required", errorCodeOf("""{"error":"ai_consent_required","message":"x"}"""))
        assertNull(errorCodeOf(""))
        assertNull(errorCodeOf(null))
        assertNull(errorCodeOf("not json"))
        assertNull(errorCodeOf("""{"message":"x"}"""))
    }

    @Test fun `chat maps 403 ai_consent_required to its own error, never a sign-in or a generic server error`() {
        val e = chatErrorFor(403, ChatErrorDto(error = "ai_consent_required", message = "Cần đồng ý"), strings)
        assertTrue(e is ChatException.AiConsentRequired)
        assertEquals("Cần đồng ý", e.message)
        // the same code on another status is not it
        assertTrue(chatErrorFor(401, ChatErrorDto(error = "ai_consent_required", message = "x"), strings) !is ChatException.AiConsentRequired)
        // other 403s keep their meaning
        assertTrue(chatErrorFor(403, ChatErrorDto(error = "age_ineligible", message = "x"), strings) is ChatException.AgeGate)
        assertTrue(chatErrorFor(403, ChatErrorDto(error = "account_required", message = "x"), strings) is ChatException.AuthRequired)
    }

    @Test fun `the account-required interceptor does not read it as a sign-in`() {
        assertFalse(AccountRequiredInterceptor.isAccountRequired(403, """{"error":"ai_consent_required"}"""))
    }

    @Test fun `translate and Messenger photo keep the named 403 reason so the sheet can open`() {
        assertTrue(NetworkError.Http(403, "ai_consent_required").isAiConsentRequired())
        // the plain mapper keeps only the status line: "Forbidden" cannot be told from any other 403
        assertFalse(NetworkError.Http(403, "Forbidden").isAiConsentRequired())
        assertFalse(NetworkError.Http(401, "ai_consent_required").isAiConsentRequired())
        assertFalse(NetworkError.NoConnectivity.isAiConsentRequired())
        fun src(p: String) = File("src/main/java/com/tappyai/app/$p").let { if (it.exists()) it else File("app/" + it.path) }.readText()
        assertTrue(src("translate/data/RealTranslateRepository.kt").contains("reasonedApiCall {"))
        assertTrue(src("messaging/data/MessagingRepository.kt").contains("reasonedApiCall {\n            val part"))
    }

    @Test fun `each state has its own word in Settings`() {
        // granted / not allowed (refused and withdrawn read the same) / not asked yet / needs confirming again (new 01/12: server `stale`)
        assertEquals(4, AiConsentState.values().map(::aiConsentValueRes).toSet().size)
        assertEquals(aiConsentValueRes(AiConsentState.Refused), aiConsentValueRes(AiConsentState.Withdrawn))
    }

    @Test fun `server state maps to the row, the tap and falls back to the device`() {
        fun s(state: String, v: String = "2") = parseServerAiConsent("""{"state":"$state","granted":null,"decision":null,"version":null,"currentVersion":$v}""")
        assertEquals(AiConsentState.Granted, s("agreed")?.state)
        assertEquals(AiConsentState.Refused, s("refused")?.state)
        assertEquals(AiConsentState.Withdrawn, s("withdrawn")?.state)
        assertEquals(AiConsentState.Undecided, s("ios_unasked")?.state)
        assertEquals(AiConsentState.Undecided, s("web_only")?.state)
        assertEquals(AiConsentState.Stale, s("stale")?.state)
        assertEquals(3, s("agreed", "3")?.currentVersion)
        assertNull(parseServerAiConsent(null))
        assertNull(parseServerAiConsent(""))
        assertNull(parseServerAiConsent("not json"))
        assertNull(parseServerAiConsent("""{"state":"brand_new"}"""))
        assertNull(parseServerAiConsent("""{"error":"unauthorized"}"""))
        // the server's word wins; no server word = the device's answer
        assertEquals(AiConsentState.Stale, effectiveAiConsentState(AiConsentState.Stale, AiConsentState.Granted))
        assertEquals(AiConsentState.Granted, effectiveAiConsentState(null, AiConsentState.Granted))
        // only "allowed" offers taking it back; stale and the rest open the sheet
        assertTrue(aiConsentRowOffersWithdraw(AiConsentState.Granted))
        assertFalse(aiConsentRowOffersWithdraw(AiConsentState.Stale))
        assertFalse(aiConsentRowOffersWithdraw(AiConsentState.Undecided))
    }

    // ── what is stored on the device ───────────────────────────────────────────────────────────────────────────────────────
    @Test fun `state follows the answer and the version`() {
        fun rec(v: Int, g: Boolean, d: String) = AiConsentRecord(v, g, d, 1L)
        assertEquals(AiConsentState.Undecided, aiConsentStateOf(null))
        assertEquals(AiConsentState.Granted, aiConsentStateOf(rec(2, true, "agreed")))
        assertEquals(AiConsentState.Refused, aiConsentStateOf(rec(2, false, "refused")))
        assertEquals(AiConsentState.Withdrawn, aiConsentStateOf(rec(2, false, "withdrawn")))
        // an answer to an older disclosure does not carry over (the server's `stale`)
        assertEquals(AiConsentState.Undecided, aiConsentStateOf(rec(1, true, "agreed")))
        assertEquals(AiConsentState.Undecided, aiConsentStateOf(rec(3, false, "refused")))
    }

    @Test fun `a stored record round-trips and garbage is nothing`() {
        val r = AiConsentRecord(2, false, "withdrawn", 1_700_000_000_000L)
        assertEquals(r, decodeAiConsentRecord(r.encode()))
        assertNull(decodeAiConsentRecord(null))
        assertNull(decodeAiConsentRecord(""))
        assertNull(decodeAiConsentRecord("2|maybe|agreed|1"))
        assertNull(decodeAiConsentRecord("x|true|agreed|1"))
        assertNull(decodeAiConsentRecord("2|true|agreed"))
    }

    // ── the words ──────────────────────────────────────────────────────────────────────────────────────────────────────────
    private fun resFile(dir: String): File =
        File("src/main/res/$dir/strings_aiconsent.xml").let { if (it.exists()) it else File("app/" + it.path) }

    private fun names(dir: String): Map<String, String> =
        Regex("""<string name="([a-z0-9_]+)">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(resFile(dir).readText()).associate { it.groupValues[1] to it.groupValues[2] }

    @Test fun `vi and en carry the same keys and none is blank`() {
        val en = names("values")
        val vi = names("values-vi")
        assertTrue(en.size >= 20)
        assertEquals(en.keys, vi.keys)
        (en + vi.mapKeys { "vi:" + it.key }).forEach { (k, v) -> assertTrue("blank: $k", v.isNotBlank()) }
        // every string the screens use exists
        listOf("title", "body", "agree", "decline", "saving", "save_failed", "refusal", "chat_needed", "open_cta", "retry_hint",
            "settings_title", "settings_desc", "withdraw_title", "withdraw_body", "withdraw_confirm", "withdraw_cancel").forEach {
            assertTrue("missing ai_consent_$it", "ai_consent_$it" in en)
        }
    }

    @Test fun `the disclosure names the recipient, the data, the purpose and how to say no, in both languages`() {
        val en = names("values").getValue("ai_consent_body")
        val vi = names("values-vi").getValue("ai_consent_body")
        listOf(en, vi).forEach {
            assertTrue(it.contains("OpenAI"))
            assertTrue(it.contains("30"))
            assertTrue(it.contains("Serper"))
        }
        assertTrue(en.contains("Purpose") && en.contains("You can say no") && en.contains("withdraw"))
        assertTrue(vi.contains("Mục đích") && vi.contains("Bạn có thể không đồng ý") && vi.contains("thu hồi"))
        // the placeholders match too: the same number of paragraph breaks and bullets
        assertEquals(en.split("\\n\\n").size, vi.split("\\n\\n").size)
        assertEquals(en.count { it == '•' }, vi.count { it == '•' })
    }
}
