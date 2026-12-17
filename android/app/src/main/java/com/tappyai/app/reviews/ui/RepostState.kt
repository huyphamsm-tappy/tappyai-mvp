package com.tappyai.app.reviews.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tappyai.app.R
import com.tappyai.app.profile.data.ProfileCollectionsRepository
import com.tappyai.app.profile.data.ShareHistoryRecorder
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult

/** The rail's one-tap repost button: [reposted] turns the icon green, [busy] dims it and ignores taps. */
internal class RailRepost(val reposted: Boolean, val busy: Boolean, val onClick: () -> Unit)

/**
 * The clip rail's repost button state: unknown (= not reposted) per card, like the web; the
 * same [RepostMachine] as the share-sheet row. Null (button hidden) on the viewer's own clip.
 * A failure shows the server `message`, else the generic sentence, as a short Toast.
 */
@Composable
internal fun rememberRepostRail(reviewId: String, isMe: Boolean): RailRepost? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(reviewId) { mutableStateOf(RepostState()) }
    if (isMe) return null
    val generic = stringResource(R.string.share_v6_repost_failed)
    return RailRepost(reposted = state.reposted, busy = state.busy) {
        val before = state
        if (RepostMachine.actionFor(before) != null) {
            state = RepostMachine.begin(before)
            scope.launch {
                val repository = runCatching {
                    EntryPointAccessors.fromApplication(context.applicationContext, ShareHistoryRecorder.Deps::class.java).collectionsRepository()
                }.getOrNull()
                state = if (repository == null) RepostMachine.failed(before, null) else RepostMachine.perform(repository, reviewId, before)
                // GA4 review_repost: a successful ADD only, no parameters (never the review id).
                if (!before.reposted && state.reposted) {
                    runCatching {
                        EntryPointAccessors.fromApplication(context.applicationContext, ShareHistoryRecorder.Deps::class.java).analytics().track("review_repost")
                    }
                }
                if (state.failed) Toast.makeText(context, state.errorMessage ?: generic, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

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
