package com.tappyai.app.groupdining.data

import com.tappyai.app.R
import com.tappyai.core.common.StringProvider
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.moderationMessage
import javax.inject.Inject

/**
 * [context] tailors the ambiguous 400/403 cases to the action in flight, since the backend reuses
 * 400 for both "invalid input" and "group is full (max 10)", and 403 only occurs on suggest
 * (creator-only).
 */
enum class GroupAction { Create, Load, Join, Suggest, Manage, Leave, Delete, Vote, Bill }

/**
 * Maps a [NetworkError] to a short user-facing message for the Group Dining screens, resolved via
 * [StringProvider] so it respects the user's selected app language. Raw exception/HTTP/DB text is
 * never surfaced — only status-code-derived, human-readable copy.
 */
class GroupErrorMessages @Inject constructor(
    private val stringProvider: StringProvider,
) {
    /** The one sentence for any failure of the group picture (too big, unreadable, refused). */
    fun avatarFailure(): String = stringProvider.get(R.string.groupdining_avatar_error)

    fun toUserMessage(error: NetworkError, action: GroupAction): String = error.moderationMessage() ?: when (error) { // moderation first: its 403 is not "creator only"
        is NetworkError.NoConnectivity -> stringProvider.get(R.string.groupdining_error_no_connectivity)
        is NetworkError.ServerUnreachable -> stringProvider.get(R.string.network_error_server_unreachable)
        is NetworkError.Timeout -> stringProvider.get(R.string.groupdining_error_timeout)
        is NetworkError.Http -> when (error.code) {
            401 -> stringProvider.get(R.string.groupdining_error_session_expired)
            403 -> stringProvider.get(R.string.groupdining_error_creator_only)
            404 -> stringProvider.get(R.string.groupdining_not_found_message)
            429 -> stringProvider.get(R.string.groupdining_error_rate_limited)
            400 -> when (action) {
                GroupAction.Join -> stringProvider.get(R.string.groupdining_error_join_400)
                GroupAction.Create -> stringProvider.get(R.string.groupdining_error_create_400)
                // The only 400s the server sends here: `group_full` (accepting) and `creator_cannot_leave`; a bill the server refuses.
                GroupAction.Manage -> stringProvider.get(R.string.groupdining_error_full)
                GroupAction.Leave -> stringProvider.get(R.string.groupdining_error_leader_cannot_leave)
                GroupAction.Bill -> stringProvider.get(R.string.groupdining_bill_invalid)
                else -> stringProvider.get(R.string.groupdining_error_generic)
            }
            in 500..599 -> stringProvider.get(R.string.groupdining_error_server)
            else -> stringProvider.get(R.string.groupdining_error_generic)
        }
        is NetworkError.Serialization -> stringProvider.get(R.string.groupdining_error_generic)
        is NetworkError.Unknown -> stringProvider.get(R.string.groupdining_error_generic)
    }
}
