package com.tappyai.app.groupdining

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.tappyai.app.groupdining.data.GroupAction
import com.tappyai.app.groupdining.data.GroupErrorMessages
import com.tappyai.app.groupdining.data.BillDraft
import com.tappyai.app.groupdining.data.GroupRepository
import com.tappyai.app.groupdining.data.MemberAction
import com.tappyai.app.navigation.AppRoute
import com.tappyai.core.common.UiState
import com.tappyai.core.datastore.PreferencesDataSource
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import com.tappyai.features.auth.data.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State for the Group Dining **detail** screen (the web `/group/[id]` → `GroupPage`). Loads the
 * group from `GET /api/group?id=`, decides the creator-vs-member view from the signed-in user's id,
 * and drives the two member actions (join, and — creator-only — request an AI suggestion). Mirrors
 * the web's control flow exactly; the backend owns every rule (ownership, the 10-member cap, the
 * suggestion itself). "Already joined" is persisted per-group in [PreferencesDataSource], the native
 * analog of the web's `localStorage.joined_group_<id>`, so a returning member sees the joined state.
 */
@HiltViewModel
class GroupDetailViewModel @Inject constructor(
    private val repository: GroupRepository,
    private val prefs: PreferencesDataSource,
    private val logger: LoggerProvider,
    private val groupErrorMessages: GroupErrorMessages,
    @ApplicationContext private val appContext: Context,
    authRepository: AuthRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val groupId: String = savedStateHandle.toRoute<AppRoute.GroupDetail>().groupId

    /** Path appended to the public web origin to build the shareable link (`<origin>/group/<id>`). */
    val groupLinkPath: String = "group/$groupId"

    /** Read once (mirrors the web's `supabase.auth.getUser()`); null when signed out. */
    private val currentUserId: String? = authRepository.currentUserId()

    var uiState by mutableStateOf<UiState<Group>>(UiState.Loading)
        private set

    /** True when [group] is loaded and the signed-in user created it. */
    fun isCreator(group: Group): Boolean = GroupRules.isCreator(group, currentUserId)

    /** The signed-in user's id for [GroupRules]; null when signed out. */
    val userId: String? get() = currentUserId

    /** Whether this user has already joined (persisted; also set optimistically after a join). */
    var joined by mutableStateOf(false)
        private set

    // ---- Join form (non-creator) ----
    var joinName by mutableStateOf("")
        private set
    var joinBudget by mutableStateOf<BudgetOption?>(null)
        private set
    var joinFoodPrefs by mutableStateOf("")
        private set
    var joinDietary by mutableStateOf("")
        private set
    var joinArea by mutableStateOf("")
        private set
    var joining by mutableStateOf(false)
        private set
    var joinError by mutableStateOf<String?>(null)
        private set

    var suggesting by mutableStateOf(false)
        private set

    /** One-shot messages (suggest failures) → a Toast, matching the web's `alert()`. */
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            joined = prefs.getBoolean(joinedKey(groupId)).first() == true
        }
        load()
    }

    fun load() {
        loadJob?.cancel()
        // A refresh after join / suggest / vote must not blank the group behind a spinner: the screen stays as it is until the new data lands.
        val showing = uiState as? UiState.Success<Group>
        if (showing == null) uiState = UiState.Loading
        loadJob = viewModelScope.launch {
            uiState = when (val result = repository.getGroup(groupId)) {
                is NetworkResult.Success -> UiState.Success(result.data)
                is NetworkResult.Error -> {
                    if (showing != null && (result.error as? NetworkError.Http)?.code != 404) { logger.e(TAG, "refresh failed: ${result.error}"); return@launch }
                    // 404 = no such group → the web's "Không tìm thấy nhóm này" (rendered from Empty).
                    if ((result.error as? NetworkError.Http)?.code == 404) {
                        UiState.Empty
                    } else {
                        logger.e(TAG, "getGroup failed: ${result.error}")
                        UiState.Error(groupErrorMessages.toUserMessage(result.error, GroupAction.Load))
                    }
                }
            }
        }
    }

    fun onJoinNameChange(v: String) {
        if (v.length <= MAX_MEMBER_NAME) joinName = v
        if (joinError != null) joinError = null
    }

    fun onJoinBudgetChange(b: BudgetOption) { joinBudget = b }
    fun onJoinFoodPrefsChange(v: String) { joinFoodPrefs = v }
    fun onJoinDietaryChange(v: String) { joinDietary = v }
    fun onJoinAreaChange(v: String) { joinArea = v }

    /** Required fields mirror the web form: name, budget, area (food/dietary optional). */
    val canSubmitJoin: Boolean
        get() = joinName.isNotBlank() && joinBudget != null && joinArea.isNotBlank() && !joining

    fun join() {
        val budget = joinBudget
        if (joinName.isBlank() || budget == null || joinArea.isBlank() || joining) return
        joining = true
        joinError = null
        viewModelScope.launch {
            when (val result = repository.joinGroup(
                id = groupId,
                name = joinName.trim(),
                budget = budget.label,
                foodPreferences = joinFoodPrefs.trim(),
                dietaryRestrictions = joinDietary.trim(),
                area = joinArea.trim(),
            )) {
                is NetworkResult.Success -> {
                    prefs.setBoolean(joinedKey(groupId), true)
                    joined = true
                    load() // reflect the now-larger group (matches the web's post-join refetch)
                }
                is NetworkResult.Error -> {
                    logger.e(TAG, "joinGroup failed: ${result.error}")
                    joinError = groupErrorMessages.toUserMessage(result.error, GroupAction.Join)
                }
            }
            joining = false
        }
    }

    fun suggest() {
        if (suggesting) return
        suggesting = true
        viewModelScope.launch {
            when (val result = repository.suggest(groupId)) {
                is NetworkResult.Success -> {
                    val current = (uiState as? UiState.Success)?.data
                    if (current != null) {
                        // A fresh suggestion replaces the cards and clears the vote and the decision (what the web does).
                        uiState = UiState.Success(
                            current.copy(suggestion = result.data.text, cards = result.data.cards, chosenOption = null, votes = null),
                        )
                        // With cards, read the room again for the vote state.
                        if (result.data.cards.isNotEmpty()) load()
                    }
                }
                is NetworkResult.Error -> {
                    logger.e(TAG, "suggest failed: ${result.error}")
                    _messages.send(groupErrorMessages.toUserMessage(result.error, GroupAction.Suggest))
                }
            }
            suggesting = false
        }
    }

    // ---- Leader and member actions (G2-G4), picture (G8), vote (G5-G6), bill (G7) ----

    /** True while one of the writes below runs (they go one at a time, like iOS `isWorking`). */
    var isWorking by mutableStateOf(false)
        private set

    /** Set once the group is gone for this person (left, withdrew or deleted): the screen closes. */
    var didExit by mutableStateOf(false)
        private set

    var uploadingAvatar by mutableStateOf(false)
        private set

    /** The message of a refused bill save, shown inside the bill form (a toast would hide behind the keyboard). */
    var billError by mutableStateOf<String?>(null)
        private set

    fun clearBillError() { billError = null }

    /** Moves once per bill the server accepted; the bill form closes on it. */
    var billSavedCount by mutableStateOf(0)
        private set

    private fun current(): Group? = (uiState as? UiState.Success)?.data

    fun isCreatorNow(): Boolean = current()?.let { GroupRules.isCreator(it, currentUserId) } ?: false

    /** One write, then a reload: the server counts and computes, so the screen shows what it says. */
    private fun work(action: GroupAction, reload: Boolean = true, onDone: () -> Unit = {}, call: suspend () -> NetworkResult<Unit>) {
        if (isWorking) return
        isWorking = true
        viewModelScope.launch {
            when (val result = call()) {
                is NetworkResult.Success -> {
                    onDone()
                    if (reload) load()
                }
                is NetworkResult.Error -> {
                    logger.e(TAG, "group $action failed: ${result.error}")
                    // 409 already_decided / not_allowed_yet: someone else settled it first - show the new state.
                    if (action == GroupAction.Vote && (result.error as? NetworkError.Http)?.code == 409) load()
                    else {
                        val text = groupErrorMessages.toUserMessage(result.error, action)
                        if (action == GroupAction.Bill) billError = text else _messages.send(text)
                    }
                }
            }
            isWorking = false
        }
    }

    /** Accept, decline or remove (leader only). */
    fun manage(member: GroupMember, action: MemberAction) {
        if (!isCreatorNow()) return
        work(GroupAction.Manage) { repository.manageMember(groupId, member.id, action) }
    }

    /** Leave the group, or withdraw a request that is still waiting. */
    fun leave() {
        val group = current() ?: return
        if (!(GroupRules.isPending(group) || GroupRules.canLeave(group, currentUserId))) return
        work(GroupAction.Leave, reload = false, onDone = { didExit = true }) { repository.leave(groupId) }
    }

    /** Leader only; the confirmation is asked by the screen (no silent destroy). */
    fun deleteGroup() {
        if (!isCreatorNow()) return
        work(GroupAction.Delete, reload = false, onDone = { didExit = true }) { repository.deleteGroup(groupId) }
    }

    /** Leader only: the picked image goes up as it is (3 MB cap checked here, the rest by the server). */
    fun onAvatarPicked(uri: Uri) {
        if (!isCreatorNow() || uploadingAvatar) return
        uploadingAvatar = true
        viewModelScope.launch {
            val bytes = try {
                withContext(Dispatchers.IO) { appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            } catch (e: Exception) {
                logger.e(TAG, "Failed to read the picked group picture", e)
                null
            }
            val mime = appContext.contentResolver.getType(uri)
            val failure = groupErrorMessages.avatarFailure()
            if (bytes == null || bytes.size > MAX_AVATAR_BYTES || mime == null || !mime.startsWith("image/")) {
                _messages.send(failure)
            } else {
                when (val result = repository.uploadAvatar(groupId, bytes, mime)) {
                    is NetworkResult.Success -> load()
                    is NetworkResult.Error -> {
                        logger.e(TAG, "group avatar failed: ${result.error}")
                        _messages.send(failure)
                    }
                }
            }
            uploadingAvatar = false
        }
    }

    fun vote(card: GroupCard) {
        val group = current() ?: return
        if (!GroupRules.canVote(group, currentUserId)) return
        work(GroupAction.Vote) { repository.vote(groupId, card.id) }
    }

    /** The leader settles a tie. */
    fun choose(card: GroupCard) {
        val group = current() ?: return
        if (!GroupRules.canChoose(group, currentUserId)) return
        work(GroupAction.Vote) { repository.choose(groupId, card.id) }
    }

    fun saveBill(draft: BillDraft) {
        billError = null
        work(GroupAction.Bill, onDone = { billSavedCount++ }) { repository.saveBill(groupId, draft) }
    }

    fun markPaid(key: String, paid: Boolean) = work(GroupAction.Bill) { repository.markPaid(groupId, key, paid) }

    fun deleteBill() = work(GroupAction.Bill) { repository.deleteBill(groupId) }

    private companion object {
        /** Same ceiling as a profile picture and the server's. */
        const val MAX_AVATAR_BYTES = 3 * 1024 * 1024
        const val TAG = "GroupDetailViewModel"
        // Matches the web join form's name maxLength.
        const val MAX_MEMBER_NAME = 50
        fun joinedKey(id: String) = "group_joined_$id"
    }
}
