package com.tappyai.features.auth.ui.login

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.core.common.StringProvider
import com.tappyai.core.common.UiState
import com.tappyai.core.navigation.TappyNavigator
import com.tappyai.core.network.NetworkResult
import com.tappyai.features.auth.R
import com.tappyai.features.auth.data.AuthRepository
import com.tappyai.features.auth.data.GoogleSignInClient
import com.tappyai.features.auth.data.SessionNotice
import com.tappyai.features.auth.navigation.AuthRoute
import com.tappyai.features.auth.ui.NetworkErrorMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named

/**
 * Deliberately does **not** navigate away on a successful Google/Facebook sign-in — the
 * top-level `AuthGate` (M6, `:app`) observes `AuthRepository.isSignedIn` reactively and
 * switches graphs itself. `features:auth` has no business knowing what destination exists
 * *after* auth (that's `:app`'s composition-root concern, and would otherwise leak a
 * cross-module route dependency). This ViewModel only owns navigation *within* its own auth
 * graph — e.g. Login → EmailOtpVerification.
 */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val googleSignInClient: GoogleSignInClient,
    private val navigator: TappyNavigator,
    private val networkErrorMessages: NetworkErrorMessages,
    private val stringProvider: StringProvider,
    @Named("isDebug") val isDebug: Boolean,
) : ViewModel() {

    /** Debug builds only — see [AuthRepository.enterDebugGuest]. A no-op in release. */
    fun onDebugGuestClick() = authRepository.enterDebugGuest()

    var email by mutableStateOf("")
        private set

    private val _uiState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val uiState: StateFlow<UiState<Unit>> = _uiState.asStateFlow()

    init {
        // A saved account session that could not be restored on launch: say so once, instead of
        // the person silently becoming a guest.
        authRepository.sessionNotice.value?.let { notice ->
            val text = when (notice) {
                SessionNotice.Expired -> R.string.auth_session_expired
                SessionNotice.Offline -> R.string.auth_session_offline
            }
            _uiState.value = UiState.Error(stringProvider.get(text))
            authRepository.acknowledgeSessionNotice()
        }
    }

    fun onEmailChange(value: String) {
        email = value
    }

    var password by mutableStateOf("")
        private set

    fun onPasswordChange(value: String) {
        password = value
    }

    /**
     * The web card's email + password sign-in. Every refusal shows the same message — the
     * provider's own text ("user not found" vs "wrong password") would make this form an
     * account-enumeration oracle, the rule the web applies too. Success needs no navigation here:
     * the session flipping to Authenticated routes the app, as for Google.
     */
    fun onPasswordSignInClick() {
        val emailValue = email.trim()
        if (emailValue.isEmpty() || password.isEmpty() || _uiState.value is UiState.Loading) return
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            when (authRepository.signInWithPassword(emailValue, password)) {
                is NetworkResult.Success -> _uiState.value = UiState.Success(Unit)
                is NetworkResult.Error -> _uiState.value = UiState.Error(stringProvider.get(R.string.auth_signin_failed))
            }
        }
    }

    /**
     * "Tiếp tục với tư cách Khách" — the web's `handleGuest` returns to where the visitor came from.
     * Reached from inside the app, that is the shell still on the back stack ([popBack]); on a cold
     * start with no session at all, a guest session is created and the session change routes on.
     */
    fun onContinueAsGuest(popBack: () -> Boolean) {
        if (popBack()) return
        viewModelScope.launch { authRepository.ensureAnonymousSession() }
    }

    fun onGoogleSignInClick(context: Context) {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            val credentialResult = googleSignInClient.requestGoogleIdToken(context)
            val credential = credentialResult.getOrNull()
            if (credential == null) {
                _uiState.value = UiState.Error(
                    credentialResult.exceptionOrNull()?.message
                        ?: stringProvider.get(R.string.auth_google_signin_cancelled),
                )
                return@launch
            }

            when (val result = authRepository.signInWithGoogleIdToken(credential.idToken, credential.nonce)) {
                is NetworkResult.Success -> _uiState.value = UiState.Success(Unit)
                is NetworkResult.Error -> _uiState.value = UiState.Error(networkErrorMessages.toUserMessage(result.error))
            }
        }
    }

    fun onFacebookSignInClick() {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            // Success here only means the browser/Custom-Tab launched — the flow itself
            // completes later via the tappyai://auth-callback deep link (M7), not this call.
            when (val result = authRepository.startFacebookSignIn()) {
                is NetworkResult.Success -> _uiState.value = UiState.Idle
                is NetworkResult.Error -> _uiState.value = UiState.Error(networkErrorMessages.toUserMessage(result.error))
            }
        }
    }

    /**
     * Zalo sign-in — architecturally like Google (a Custom Tab that needs an Activity [context]),
     * not like Facebook (Supabase-internal). Opens the web Zalo OAuth flow in a Chrome Custom Tab
     * via [ZaloSignInClient]; the session lands later through the `tappyai://auth-callback` deep
     * link (`AuthRepository.handleOAuthRedirectIntent`), the same completion path Google/Facebook
     * use — so, like them, this does not flip UI state or navigate itself.
     */
    fun onZaloSignInClick(context: Context) {
        authRepository.startZaloSignIn(context)
    }

    fun onSendEmailOtpClick() {
        val emailValue = email.trim()
        if (emailValue.isEmpty()) {
            _uiState.value = UiState.Error(stringProvider.get(R.string.auth_enter_email_first))
            return
        }

        viewModelScope.launch {
            _uiState.value = UiState.Loading
            when (val result = authRepository.sendEmailOtp(emailValue)) {
                is NetworkResult.Success -> {
                    _uiState.value = UiState.Idle
                    navigator.navigateTo(AuthRoute.EmailOtpVerification(emailValue))
                }
                is NetworkResult.Error -> _uiState.value = UiState.Error(networkErrorMessages.toUserMessage(result.error))
            }
        }
    }
}
