package com.tappyai.app.reviews.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.app.R
import com.tappyai.app.messaging.data.MessagingRepository
import com.tappyai.app.reviews.data.Review
import com.tappyai.app.reviews.data.ReviewErrorMessages
import com.tappyai.app.reviews.data.ReviewProfile
import com.tappyai.app.reviews.data.ReviewsRepository
import com.tappyai.app.safety.SafetyRepository
import com.tappyai.app.safety.withoutHidden
import com.tappyai.core.common.StringProvider
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.network.NetworkResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * An author's public profile: their identity (GET /api/users/{id}) plus their reviews
 * (GET /api/reviews/feed?userId=…). Both are needed — the header shows the name/avatar from the
 * profile and the stats are summed from the reviews list, exactly as the seed version did.
 */
data class ReviewProfileUiState(
    val profile: ReviewProfile? = null,
    val reviews: List<Review> = emptyList(),
    /** Posts this person reposted to their profile (`reshared=true`); merged into the "Chia sẻ" tab. */
    val resharedReviews: List<Review> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val isTogglingFollow: Boolean = false,
    /** "Nhắn tin" is starting (or reopening) the conversation with this person. */
    val isOpeningMessage: Boolean = false,
    /** The last "Nhắn tin" did not open a conversation. ONE sentence on purpose: "blocked", "not allowed to reach you" and "no such account" are indistinguishable — the web does the same. */
    val messageFailed: Boolean = false,
    /**
     * The viewer has BLOCKED this person (web `iBlocked`): the profile shows "Bạn đã chặn người này…" with a
     * "Bỏ chặn" button instead of the profile or a generic load error.
     */
    val isBlocked: Boolean = false,
)

@HiltViewModel
class ReviewProfileViewModel @Inject constructor(
    private val repository: ReviewsRepository,
    private val logger: LoggerProvider,
    private val reviewErrorMessages: ReviewErrorMessages,
    private val stringProvider: StringProvider,
    private val safety: SafetyRepository,
    private val messaging: MessagingRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReviewProfileUiState())
    val uiState: StateFlow<ReviewProfileUiState> = _uiState.asStateFlow()

    /** A signed-in, non-guest member can message; a visitor is offered nothing (the web sends them to the login page, exactly like Follow). */
    val canMessage: Boolean get() = safety.isMember

    /**
     * "Nhắn tin" on ANOTHER person's profile — the web's `handleMessage`: the existing start-direct route (it deduplicates per pair, so an existing conversation is simply
     * reopened), then the conversation itself. A refusal is deliberately ONE sentence ([ReviewProfileUiState.messageFailed]).
     */
    fun openMessage(userId: String, onThread: (String) -> Unit) {
        if (_uiState.value.isOpeningMessage || !canMessage) return
        _uiState.update { it.copy(isOpeningMessage = true, messageFailed = false) }
        viewModelScope.launch {
            when (val result = messaging.startDirect(userId)) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(isOpeningMessage = false) }
                    onThread(result.data)
                }
                is NetworkResult.Error -> {
                    logger.e("ReviewProfileVM", "Start direct failed: ${result.error}")
                    _uiState.update { it.copy(isOpeningMessage = false, messageFailed = true) }
                }
            }
        }
    }

    private var loadedUserId: String? = null
    private var loadJob: Job? = null

    init {
        // A report or a block made on a screen above this one takes effect on the grid at once, without a refetch.
        viewModelScope.launch {
            combine(safety.blockedIds, safety.reportedIds) { blocked, reported -> blocked to reported }
                .collect { (blocked, reported) ->
                    _uiState.update { s ->
                        s.copy(
                            reviews = s.reviews.withoutHidden(blocked, reported, safety.me),
                            resharedReviews = s.resharedReviews.withoutHidden(blocked, reported, safety.me),
                            isBlocked = loadedUserId?.let { it in blocked } ?: false,
                        )
                    }
                }
        }
    }

    fun load(userId: String) {
        if (loadedUserId == userId) return
        loadedUserId = userId
        _uiState.update { it.copy(isBlocked = userId in safety.blockedIds.value) }
        reload(userId)
    }

    /** "Bỏ chặn" on the blocked strip: lifts the block on the server, then reloads the profile. [onResult] gets whether it worked. */
    fun unblock(onResult: (Boolean) -> Unit) {
        val userId = loadedUserId ?: return
        viewModelScope.launch {
            val ok = safety.unblock(userId)
            if (ok) reload(userId)
            onResult(ok)
        }
    }

    fun retry() {
        loadedUserId?.let { reload(it) }
    }

    private fun reload(userId: String) {
        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = true, error = null) }
        loadJob = viewModelScope.launch {
            val profileResult = repository.getUserProfile(userId)
            val reviewsResult = repository.getFeed(page = 0, limit = REVIEWS_LIMIT, sort = "latest", userId = userId)

            val profile = (profileResult as? NetworkResult.Success)?.data
            val reviews = (reviewsResult as? NetworkResult.Success)?.data

            if (profile == null && reviews == null) {
                val error = (profileResult as? NetworkResult.Error)?.error
                    ?: (reviewsResult as? NetworkResult.Error)?.error
                logger.e(TAG, "Profile load failed: $error")
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = error?.let { networkError -> reviewErrorMessages.toUserMessage(networkError) }
                            ?: stringProvider.get(R.string.reviews_error_generic),
                    )
                }
                return@launch
            }
            // The posts this person REPOSTED fill their "Chia sẻ" tab too. Best effort: a failure here is an empty list, never a broken profile.
            val reshared = (repository.getFeed(page = 0, limit = REVIEWS_LIMIT, sort = "latest", userId = userId, reshared = true) as? NetworkResult.Success)?.data
                ?: emptyList()
            // Fall back to the author info embedded in their reviews if the profile call failed.
            val resolvedProfile = profile ?: reviews?.firstOrNull()?.profiles ?: ReviewProfile(null, null)
            _uiState.update {
                it.copy(
                    profile = resolvedProfile,
                    resharedReviews = reshared.withoutHidden(safety.blockedIds.value, safety.reportedIds.value, safety.me),
                    // Posts this device already reported stay out of the grid (the viewer's own are never filtered).
                    reviews = (reviews ?: emptyList()).withoutHidden(safety.blockedIds.value, safety.reportedIds.value, safety.me),
                    isLoading = false,
                    error = null,
                )
            }
        }
    }

    /**
     * Toggles follow on the loaded profile. Optimistically flips [ReviewProfile.isFollowing] and
     * nudges [ReviewProfile.followerCount] by ±1 so the button reacts instantly, then reconciles
     * with the server's authoritative following state (reverting both on failure). No-op on the
     * caller's own profile ([ReviewProfile.isSelf], which the backend 400s) or while a toggle is
     * already in flight.
     */
    fun toggleFollow() {
        val userId = loadedUserId ?: return
        val profile = _uiState.value.profile ?: return
        if (profile.isSelf || _uiState.value.isTogglingFollow) return
        val target = !profile.isFollowing
        _uiState.update {
            it.copy(
                isTogglingFollow = true,
                profile = profile.copy(
                    isFollowing = target,
                    followerCount = (profile.followerCount + if (target) 1 else -1).coerceAtLeast(0),
                ),
            )
        }
        viewModelScope.launch {
            when (val result = repository.toggleFollow(userId)) {
                is NetworkResult.Success -> _uiState.update { s ->
                    s.copy(isTogglingFollow = false, profile = s.profile?.copy(isFollowing = result.data))
                }
                is NetworkResult.Error -> {
                    logger.e(TAG, "Toggle follow failed: ${result.error}")
                    _uiState.update { s ->
                        s.copy(
                            isTogglingFollow = false,
                            profile = s.profile?.copy(
                                isFollowing = profile.isFollowing,
                                followerCount = profile.followerCount,
                            ),
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val TAG = "ReviewProfileViewModel"
        const val REVIEWS_LIMIT = 20
    }
}
