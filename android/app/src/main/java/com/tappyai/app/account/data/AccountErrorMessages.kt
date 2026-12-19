package com.tappyai.app.account.data

import com.tappyai.app.R
import com.tappyai.core.common.StringProvider
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.moderationMessage
import javax.inject.Inject

/**
 * Maps a [NetworkError] to a short user-facing message for the Account screens, resolved via
 * [StringProvider] so it respects the user's selected app language. Never surfaces raw
 * exception/HTTP text. A 401 from `/api/profile` means the Bearer session is missing or expired —
 * surfaced distinctly so the user knows to re-authenticate (session expiration).
 */
class AccountErrorMessages @Inject constructor(
    private val stringProvider: StringProvider,
) {
    fun toUserMessage(error: NetworkError): String = error.moderationMessage() ?: when (error) {
        is NetworkError.NoConnectivity -> stringProvider.get(R.string.account_error_no_connectivity)
        is NetworkError.ServerUnreachable -> stringProvider.get(R.string.network_error_server_unreachable)
        is NetworkError.Timeout -> stringProvider.get(R.string.account_error_timeout)
        is NetworkError.Http -> when (error.code) {
            401 -> stringProvider.get(R.string.account_error_session_expired)
            in 500..599 -> stringProvider.get(R.string.account_error_server)
            else -> stringProvider.get(R.string.account_error_generic)
        }
        is NetworkError.Serialization -> stringProvider.get(R.string.account_error_generic)
        is NetworkError.Unknown -> stringProvider.get(R.string.account_error_generic)
    }
}
