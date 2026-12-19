package com.tappyai.app.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.app.language.AppLanguage
import com.tappyai.app.language.LanguageManager
import com.tappyai.app.notifications.TappyNotificationPreferences
import com.tappyai.app.profile.data.SettingsErrorMessages
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.network.NetworkResult
import com.tappyai.features.auth.data.AuthRepository
import com.tappyai.app.AppearanceMode
import com.tappyai.app.AppearanceStore
import com.tappyai.app.account.data.AccountDeletionApi
import com.tappyai.app.account.data.DeleteAccountRequestDto
import com.tappyai.app.account.data.DeleteOutcome
import com.tappyai.app.account.data.deleteOutcomeFor
import com.tappyai.app.account.data.isDeleteConfirmWord
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * State for the Settings screen's Sign Out row — the one previously-missing piece of the web's
 * `SignOutButton` (`supabase.auth.signOut()` → navigate to `/login`). [AuthRepository.signOut]
 * already exists (Phase 1B) and already tears down the Supabase session + clears
 * [com.tappyai.core.security.TokenProvider]; once it completes, [AuthSessionState] flips to
 * `Unauthenticated` and `AppNavHost`'s own reactive `LaunchedEffect` (already built, unrelated to
 * this screen) navigates to Login with the whole back stack cleared — so this ViewModel needs no
 * navigation callback of its own, exactly mirroring how the web's redirect is a side effect of the
 * auth state change, not something `SignOutButton` drives directly.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val languageManager: LanguageManager,
    private val logger: LoggerProvider,
    private val settingsErrorMessages: SettingsErrorMessages,
    @ApplicationContext private val appContext: android.content.Context,
    private val appearance: AppearanceStore,
    private val deletionApi: AccountDeletionApi,
    private val membership: com.tappyai.app.membership.data.MembershipRepository,
) : ViewModel() {

    // ── In-app account deletion (UAT3 P0) ────────────────────────────────────────────────────
    //
    // Offered only where the server says it can keep the promise (`flags.accountSelfDelete` from
    // GET /api/config); otherwise the row stays the request-by-email flow. A failed config read is
    // "not offered" — never a button the server would refuse.

    var selfDeleteEnabled by mutableStateOf(false)
        private set

    /**
     * R29: whether the account has an ACTIVE paid plan, from the data the app already reads (`GET /api/subscription`,
     * the same source as the Premium badge). null = the app does not know (offline / not read yet) → the confirmation
     * uses the generic plan line. No new field or endpoint.
     */
    var paidPlan by mutableStateOf<Boolean?>(null)
        private set

    /** null = idle; otherwise the last answer (or [DeletePhase.InFlight]). */
    var deletePhase by mutableStateOf<DeletePhase?>(null)
        private set

    init {
        viewModelScope.launch {
            paidPlan = (membership.getStatus() as? NetworkResult.Success)?.data?.isPro
        }
        viewModelScope.launch {
            selfDeleteEnabled = runCatching { deletionApi.config().flags.accountSelfDelete }
                .onFailure { logger.e(TAG, "config read failed: ${it.javaClass.simpleName}") }
                .getOrDefault(false)
        }
    }

    fun deleteAccount(typed: String) {
        if (!isDeleteConfirmWord(typed) || deletePhase == DeletePhase.InFlight) return
        deletePhase = DeletePhase.InFlight
        viewModelScope.launch {
            val outcome = runCatching { deleteOutcomeFor(deletionApi.deleteAccount(DeleteAccountRequestDto(typed.trim())).code()) }
                .getOrDefault(DeleteOutcome.Failed)
            // Counts only in the log — never the user or the typed word.
            logger.i(TAG, "self-delete outcome=$outcome")
            deletePhase = DeletePhase.Answered(outcome)
        }
    }

    fun clearDeleteError() {
        if (deletePhase is DeletePhase.Answered && (deletePhase as DeletePhase.Answered).outcome != DeleteOutcome.Deleted) deletePhase = null
    }

    /**
     * After "Deleted": the account no longer exists server-side. The session is torn down only
     * when the person dismisses the confirmation, so they read what happens next first;
     * [AuthRepository.signOut] clears the local session even if the remote call fails for a user
     * that is gone, and AppNavHost then routes to Login.
     */
    fun finishAfterDeletion() {
        viewModelScope.launch { authRepository.signOut() }
    }

    /** "Giao diện": Theo hệ thống / Sáng / Tối — the same store MainActivity resolves the theme from. */
    val appearanceMode: StateFlow<AppearanceMode> = appearance.mode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), appearance.initialMode())

    fun selectAppearance(mode: AppearanceMode) {
        viewModelScope.launch { appearance.set(mode) }
    }

    private val notificationPrefs = TappyNotificationPreferences(appContext)

    /**
     * Whether Tappy's own chime plays for notifications it classified as its own.
     *
     * This is NOT a notification switch. Turning it off leaves every notification arriving and
     * visible — it only silences the identity sound. Someone who finds the chime intrusive must be
     * able to quiet it without losing what it was announcing, so this deliberately touches neither
     * the OS permission nor delivery.
     *
     * Read from storage on construction, so the state survives rotation and process death: the
     * ViewModel is the cache, SharedPreferences is the truth.
     */
    var tappyNotificationSoundEnabled by mutableStateOf(notificationPrefs.identitySoundEnabled)
        private set

    fun setTappyNotificationSound(enabled: Boolean) {
        if (tappyNotificationSoundEnabled == enabled) return
        tappyNotificationSoundEnabled = enabled
        // Persist immediately rather than on screen exit — a process death between the two would
        // otherwise silently revert a choice the user already saw take effect.
        notificationPrefs.identitySoundEnabled = enabled
    }

    var isSigningOut by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    /**
     * When the user hasn't explicitly picked a language yet ([LanguageManager.current] == null),
     * fall back to the language the UI is ACTUALLY rendering — the system locale — never a fixed
     * default. Hardcoding English here made the row claim "🇬🇧 English" on a Vietnamese-locale
     * device while every string rendered Vietnamese, and the user's first "English" pick then
     * no-opped through [selectLanguage]'s `language == next` guard (device-reproduced 2026-07-21).
     */
    var language by mutableStateOf(
        languageManager.current
            ?: AppLanguage.fromTag(Locale.getDefault().language)
            ?: AppLanguage.English,
    )
        private set

    fun selectLanguage(next: AppLanguage) {
        if (language == next) return
        language = next
        viewModelScope.launch { languageManager.setLanguage(next) }
    }

    /**
     * True when the current session is an anonymous one, read from
     * [AuthRepository.isAnonymous] — i.e. the `is_anonymous` claim on the verified JWT.
     *
     * Deliberately NOT inferred from a null user id, a missing profile row or an absent email:
     * an anonymous session HAS a real user id (it is a real `auth.users` row), and the missing
     * profile is a consequence of anonymity, not evidence of it. Reading the claim is the only
     * authoritative answer.
     *
     * Drives which control the Settings screen offers: a guest is shown "sign in" (signing out
     * of a guest session is meaningless, and would mint a NEW anonymous identity, orphaning
     * their conversation), an account is shown "sign out" exactly as before.
     */
    val isAnonymous: Boolean
        get() = authRepository.isAnonymous()

    /**
     * "Xóa bộ nhớ đệm ảnh" (web `settings.clearCache`): removes this phone's copies of Messenger pictures
     * ([com.tappyai.app.messaging.data.ChatPhotoFiles]) and empties the image cache. The server keeps the
     * pictures, so they load again when opened. [onDone] runs on the main thread when it has finished.
     */
    fun clearPhotoCache(onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                com.tappyai.app.messaging.data.ChatPhotoFiles.clearAll(appContext.filesDir)
                com.tappyai.core.designsystem.component.clearTappyImageCache(appContext)
            }
            onDone()
        }
    }

    fun signOut() {
        if (isSigningOut) return
        isSigningOut = true
        errorMessage = null
        viewModelScope.launch {
            when (val result = authRepository.signOut()) {
                // AppNavHost reacts to the session change and tears this screen down — reset the
                // flag anyway rather than relying on that timing, so the row never reads "Signing
                // out..." indefinitely if the screen happens to still be composed for a moment.
                is NetworkResult.Success -> {
                    // The pictures this phone saved from Messenger conversations belong to the account that just left: remove them (never throws), so the next person inherits nothing.
                    withContext(Dispatchers.IO) { com.tappyai.app.messaging.data.ChatPhotoFiles.clearAll(appContext.filesDir) }
                    isSigningOut = false
                }
                is NetworkResult.Error -> {
                    logger.e(TAG, "signOut failed: ${result.error}")
                    errorMessage = settingsErrorMessages.toSignOutMessage(result.error)
                    isSigningOut = false
                }
            }
        }
    }

    private companion object {
        const val TAG = "SettingsViewModel"
    }
}

sealed interface DeletePhase {
    data object InFlight : DeletePhase
    data class Answered(val outcome: DeleteOutcome) : DeletePhase
}
