package com.tappyai.app.reviews.ui

import com.tappyai.app.profile.data.ProfileCollectionsRepository
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult

/**
 * "Repost to my profile" row of the post / clip share sheet (web parity). The state starts as
 * "not reposted" every time the sheet opens (the server is never asked); first tap POSTs
 * `{"channel":"profile"}`, a second tap on the "added" row DELETEs. Pure, so it can be tested.
 */
internal data class RepostState(
    val reposted: Boolean = false,
    val busy: Boolean = false,
    /** The server's own `message`, or null when the failure should show the generic sentence. */
    val errorMessage: String? = null,
    val failed: Boolean = false,
)

internal enum class RepostAction { Add, Remove }

internal object RepostMachine {

    /** What a tap does now: nothing while a request is in flight, else remove when reposted, else add. */
    fun actionFor(state: RepostState): RepostAction? = when {
        state.busy -> null
        state.reposted -> RepostAction.Remove
        else -> RepostAction.Add
    }

    fun begin(state: RepostState): RepostState = state.copy(busy = true, failed = false, errorMessage = null)

    fun succeeded(action: RepostAction): RepostState = RepostState(reposted = action == RepostAction.Add)

    /** A failed request leaves the row where it was and records why. */
    fun failed(before: RepostState, error: NetworkError?): RepostState =
        before.copy(busy = false, failed = true, errorMessage = serverMessageOf(error))

    /** The person-worded `message` of a server error body (e.g. 400 `own_post`); blank counts as none. */
    fun serverMessageOf(error: NetworkError?): String? =
        (error as? NetworkError.Http)?.serverMessage?.trim()?.takeIf { it.isNotEmpty() }

    /** Runs one tap against the repository and returns the next state. */
    suspend fun perform(repository: ProfileCollectionsRepository, reviewId: String, state: RepostState): RepostState {
        val action = actionFor(state) ?: return state
        val result = when (action) {
            RepostAction.Add -> repository.repostToProfile(reviewId)
            RepostAction.Remove -> repository.removeRepost(reviewId)
        }
        return when (result) {
            is NetworkResult.Success -> succeeded(action)
            is NetworkResult.Error -> failed(state.copy(busy = false), result.error)
        }
    }
}
