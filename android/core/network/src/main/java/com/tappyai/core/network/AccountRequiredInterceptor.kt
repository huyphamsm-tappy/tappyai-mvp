package com.tappyai.core.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Named

/**
 * Everything except the chat with Tappy needs an account (web PR #357). A closed route answers a visitor with
 * no session 401 `{"error":"login_required"}`, and an anonymous session 403 `{"error":"account_required"}`
 * (403, not 401, so the token refresher does not mistake it for an expired session and the app does not mint
 * another anonymous session in a loop). This interceptor recognises exactly those two answers on our own API
 * host and raises [AccountRequiredSignal]; the response itself is passed on untouched, so each screen still
 * gets its error and nothing is retried here.
 *
 * Deliberately NOT matched: a plain 401 `unauthorized` (an account whose token went stale - the refresher and
 * each screen already handle that), any other 403 (`ai_consent_required`, a restricted account, age gates),
 * and the chat and auth routes, which are open to visitors by design.
 */
class AccountRequiredInterceptor @Inject constructor(
    private val signal: AccountRequiredSignal,
    @Named("baseUrl") baseUrl: String,
) : Interceptor {

    private val apiHost = baseUrl.toHttpUrlOrNull()?.host

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (apiHost == null || request.url.host != apiHost) return response
        if (response.code != 401 && response.code != 403) return response
        val path = request.url.encodedPath
        if (!isGatedPath(path)) return response
        // peekBody copies at most the bytes asked for and leaves the real body readable for the caller.
        val snippet = try {
            response.peekBody(PEEK_BYTES).string()
        } catch (e: Exception) {
            return response
        }
        if (isAccountRequired(response.code, snippet)) signal.raise()
        return response
    }

    companion object {
        private const val PEEK_BYTES = 2048L

        private val ERROR_CODE = Regex("\"error\"\\s*:\\s*\"(login_required|account_required)\"")

        /** The chat with Tappy and the auth routes stay open to visitors. */
        fun isGatedPath(encodedPath: String): Boolean =
            !(encodedPath == "/api/chat" || encodedPath.startsWith("/api/chat/") || encodedPath.startsWith("/api/auth/"))

        /** 401 login_required or 403 account_required, by status AND body, never by status alone. */
        fun isAccountRequired(status: Int, body: String): Boolean {
            val code = ERROR_CODE.find(body)?.groupValues?.get(1) ?: return false
            return (status == 401 && code == "login_required") || (status == 403 && code == "account_required")
        }
    }
}
