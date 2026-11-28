package com.tappyai.app.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tappyai.app.R
import com.tappyai.core.designsystem.component.TappyButton
import com.tappyai.features.auth.data.AuthRepository
import com.tappyai.features.auth.data.AuthSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Whether the person holds a real account. A visitor (no session, or the anonymous session the app mints for guests) may only LOOK at
 * the tools and chat with Tappy; the rest of the product needs an account (web #357, `AccountGate`).
 */
internal fun hasAccount(state: AuthSessionState): Boolean = state == AuthSessionState.Authenticated

@HiltViewModel
class AccountGateViewModel @Inject constructor(authRepository: AuthRepository) : ViewModel() {
    val signedIn: StateFlow<Boolean> = authRepository.sessionState
        .map { hasAccount(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            authRepository.hasSession() && !authRepository.isAnonymous(),
        )
}

/** True when the person holds a real account; false for a visitor. */
@Composable
fun rememberSignedIn(): Boolean {
    val vm: AccountGateViewModel = hiltViewModel()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    return signedIn
}

/**
 * Wraps a tool that needs an account. Signed in: the content, untouched. A visitor: the content stays visible but dimmed and
 * not touchable (it also leaves the accessibility tree), with a bar above it - "Sign in to use this. You can look around; only
 * chatting with Tappy needs no account." - and a Sign in button. Tools that run entirely on the phone are locked too (web does the same).
 */
@Composable
fun AccountGate(onSignIn: () -> Unit, content: @Composable () -> Unit) {
    if (rememberSignedIn()) {
        content()
        return
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.account_gate_banner),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
            TappyButton(text = stringResource(R.string.account_gate_sign_in), onClick = onSignIn)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.45f)
                // Looks only: swallow every touch and hide the locked screen from screen readers.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                }
                .clearAndSetSemantics { },
        ) {
            content()
        }
    }
}
