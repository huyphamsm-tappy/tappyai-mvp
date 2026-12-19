package com.tappyai.app.navigation

import com.tappyai.app.R
import com.tappyai.app.account.hasAccount
import com.tappyai.app.home.SmartToolId
import com.tappyai.app.home.SMART_TOOL_CATALOGUE
import com.tappyai.features.auth.data.AuthSessionState
import com.tappyai.app.chat.data.ChatErrorDto
import com.tappyai.app.chat.data.ChatException
import com.tappyai.app.chat.data.chatErrorFor
import com.tappyai.core.common.StringProvider
import com.tappyai.core.network.AccountRequiredInterceptor
import com.tappyai.core.network.AccountRequiredSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Web #357 (28/11): everything except the chat with Tappy needs an account. The server answers a closed route with
 * 401 `login_required` (no session) or 403 `account_required` (anonymous session); the app opens sign-in over the
 * current screen, at most once per 20 s, and never for the answers that mean something else.
 */
class AccountGateTest {

    private val loginRequired = """{"error":"login_required","message":"Hãy đăng nhập để sử dụng tính năng này."}"""
    private val accountRequired = """{"error":"account_required","message":"Hãy đăng nhập để sử dụng tính năng này."}"""

    @Test
    fun `401 login_required and 403 account_required are the two account-required answers`() {
        assertTrue(AccountRequiredInterceptor.isAccountRequired(401, loginRequired))
        assertTrue(AccountRequiredInterceptor.isAccountRequired(403, accountRequired))
        // tolerant of spacing in the JSON
        assertTrue(AccountRequiredInterceptor.isAccountRequired(403, """{ "error" : "account_required" }"""))
    }

    @Test
    fun `the code and the status must agree - 403 is not login_required and 401 is not account_required`() {
        assertFalse(AccountRequiredInterceptor.isAccountRequired(403, loginRequired))
        assertFalse(AccountRequiredInterceptor.isAccountRequired(401, accountRequired))
    }

    @Test
    fun `other 401s and 403s keep their own handling`() {
        // an account whose token went stale: the refresher and the screens handle it
        assertFalse(AccountRequiredInterceptor.isAccountRequired(401, """{"error":"unauthorized"}"""))
        assertFalse(AccountRequiredInterceptor.isAccountRequired(403, """{"error":"ai_consent_required"}"""))
        assertFalse(AccountRequiredInterceptor.isAccountRequired(403, """{"error":"age_declaration_required"}"""))
        assertFalse(AccountRequiredInterceptor.isAccountRequired(403, """{"error":"forbidden"}"""))
        assertFalse(AccountRequiredInterceptor.isAccountRequired(401, ""))
        assertFalse(AccountRequiredInterceptor.isAccountRequired(403, "<html>Forbidden</html>"))
        // the words alone, outside the error field, are not the contract
        assertFalse(AccountRequiredInterceptor.isAccountRequired(403, """{"message":"account_required"}"""))
    }

    @Test
    fun `chat and auth routes stay open to visitors, every other route is gated`() {
        assertFalse(AccountRequiredInterceptor.isGatedPath("/api/chat"))
        assertFalse(AccountRequiredInterceptor.isGatedPath("/api/chat/abc"))
        assertFalse(AccountRequiredInterceptor.isGatedPath("/api/auth/anonymous"))
        assertTrue(AccountRequiredInterceptor.isGatedPath("/api/scam-shield/check"))
        assertTrue(AccountRequiredInterceptor.isGatedPath("/api/favorites"))
        assertTrue(AccountRequiredInterceptor.isGatedPath("/api/bookings"))
        // a path that merely starts with the word is not the chat route
        assertTrue(AccountRequiredInterceptor.isGatedPath("/api/chatter"))
    }

    @Test
    fun `the signal fires once, then stays quiet for 20 seconds, then fires again`() {
        var now = 1_000_000L
        val signal = AccountRequiredSignal { now }
        assertTrue(signal.raise())
        now += 1_000
        assertFalse("a second request in the same second must not stack another sign-in", signal.raise())
        now += AccountRequiredSignal.THROTTLE_MS - 2_000
        assertFalse(signal.raise())
        now += 2_000
        assertTrue("20 s after the last one it may open again", signal.raise())
    }

    @Test
    fun `a clock that jumps back does not lock the signal for ever`() {
        var now = 5_000_000L
        val signal = AccountRequiredSignal { now }
        assertTrue(signal.raise())
        now = 1_000
        assertTrue(signal.raise())
    }

    @Test
    fun `only a signed-in account has an account - a guest session and no session do not`() {
        assertTrue(hasAccount(AuthSessionState.Authenticated))
        assertFalse(hasAccount(AuthSessionState.Anonymous))
        assertFalse(hasAccount(AuthSessionState.Unauthenticated))
        assertFalse(hasAccount(AuthSessionState.Loading))
    }

    @Test
    fun `the tools a visitor may only look at are marked and their screens are wrapped`() {
        assertEquals(
            setOf(SmartToolId.Safety, SmartToolId.Scan, SmartToolId.Translate, SmartToolId.Currency, SmartToolId.Split, SmartToolId.Together),
            SMART_TOOL_CATALOGUE.filter { it.auth }.map { it.id }.toSet(),
        )
        val host = java.io.File("src/main/java/com/tappyai/app/home/HomeTabHost.kt").readText()
        for (screen in listOf("GroupDiningScreen(", "SplitBillScreen(", "ScamShieldScreen(", "ScanScreen(", "CurrencyScreen(")) {
            assertTrue("$screen must sit inside AccountGate", host.contains("AccountGate(onSignIn = onSignIn) { $screen"))
        }
    }

    private val strings = object : StringProvider {
        override fun get(resId: Int): String = if (resId == R.string.chat_error_login_required) "Đăng nhập để tiếp tục" else "res:$resId"
        override fun get(resId: Int, vararg args: Any): String = get(resId)
    }

    @Test
    fun `chat reads login_required and account_required as a sign-in request`() {
        val a = chatErrorFor(401, ChatErrorDto(error = "login_required", message = "x"), strings)
        val b = chatErrorFor(403, ChatErrorDto(error = "account_required", message = "x"), strings)
        assertTrue(a is ChatException.AuthRequired)
        assertTrue(b is ChatException.AuthRequired)
        assertEquals("Đăng nhập để tiếp tục", a.message)
        // a different 403 is not swallowed into a sign-in request
        // 28/11 (AI data consent): it is its own request - the consent sheet - still never a sign-in request (it was a generic ServerError)
        val consent = chatErrorFor(403, ChatErrorDto(error = "ai_consent_required", message = "x"), strings)
        assertTrue(consent is ChatException.AiConsentRequired)
        assertFalse(consent is ChatException.AuthRequired)
    }
}
