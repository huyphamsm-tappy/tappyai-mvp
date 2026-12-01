package com.tappyai.app.consent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The "AI data sharing" row of Settings (iOS: Profile > Settings, `aiConsent.toggle`). It shows the person's last answer on this
 * device and lets them take it back (`POST /api/ai-consent {granted:false, decision:"withdrawn"}`) or give it. There is no GET on the
 * server, so "not asked yet" means this device holds no answer - it does not mean the account is gated.
 */
@HiltViewModel
class AiConsentSettingsViewModel @Inject constructor(private val repository: AiConsentRepository) : ViewModel() {

    /** The server's own state when it could be read, otherwise the answer kept on this device. */
    val state: StateFlow<AiConsentState> = combine(repository.serverState, repository.state, ::effectiveAiConsentState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiConsentState.Undecided)

    init {
        viewModelScope.launch { repository.refresh() }
    }

    /** The withdrawal could not be recorded (the answer on the device is unchanged). */
    var withdrawFailed by mutableStateOf(false)
        private set

    var busy by mutableStateOf(false)
        private set

    fun withdraw() {
        if (busy) return
        busy = true
        withdrawFailed = false
        viewModelScope.launch {
            withdrawFailed = !repository.submit(granted = false, withdrawing = true)
            busy = false
        }
    }

    fun clearFailure() { withdrawFailed = false }
}

/** The row's value word for a state (string resource id kept out of the ViewModel). */
fun aiConsentValueRes(state: AiConsentState): Int = when (state) {
    AiConsentState.Granted -> com.tappyai.app.R.string.ai_consent_settings_on
    AiConsentState.Refused, AiConsentState.Withdrawn -> com.tappyai.app.R.string.ai_consent_settings_off
    AiConsentState.Undecided -> com.tappyai.app.R.string.ai_consent_settings_unset
    AiConsentState.Stale -> com.tappyai.app.R.string.ai_consent_settings_stale
}
