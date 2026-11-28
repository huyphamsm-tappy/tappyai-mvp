package com.tappyai.app.consent

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.app.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AiConsentViewModel @Inject constructor(private val repository: AiConsentRepository) : ViewModel() {
    var busy by mutableStateOf(false)
        private set

    /** The last "yes" could not be recorded: the sheet stays open with a retry line (web `video.consent.saveFailed`). */
    var failed by mutableStateOf(false)
        private set

    /**
     * "Agree": calls [onDone] only once the server has recorded it. "Don't allow": nothing is sent to the AI either way, so the
     * choice is recorded best-effort and [onDone] runs whatever the server answered.
     */
    fun decide(granted: Boolean, onDone: (Boolean) -> Unit) {
        if (busy) return
        busy = true
        failed = false
        viewModelScope.launch {
            val saved = repository.submit(granted)
            busy = false
            if (granted && !saved) failed = true else onDone(granted)
        }
    }
}

/**
 * The AI data-consent sheet: who receives the data (OpenAI), what is sent, why, and agree / don't allow (iOS `AIConsentSheet`,
 * same words in vi + en). It cannot be dismissed by tapping outside or Back: the person answers it.
 * [onDecided] gets the answer once it is settled; the caller then re-sends what was waiting (agree) or says why nothing was sent (no).
 */
@Composable
fun AiConsentDialog(onDecided: (Boolean) -> Unit, viewModel: AiConsentViewModel = hiltViewModel()) {
    AlertDialog(
        onDismissRequest = {},
        modifier = Modifier.testTag("ai-consent-dialog"),
        title = { Text(stringResource(R.string.ai_consent_title)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.ai_consent_body), style = MaterialTheme.typography.bodyMedium)
                if (viewModel.failed) {
                    Text(
                        stringResource(R.string.ai_consent_save_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("ai-consent-failed"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !viewModel.busy, onClick = { viewModel.decide(true, onDecided) }, modifier = Modifier.testTag("ai-consent-agree")) {
                Text(stringResource(if (viewModel.busy) R.string.ai_consent_saving else R.string.ai_consent_agree))
            }
        },
        dismissButton = {
            TextButton(enabled = !viewModel.busy, onClick = { viewModel.decide(false, onDecided) }, modifier = Modifier.testTag("ai-consent-decline")) {
                Text(stringResource(R.string.ai_consent_decline))
            }
        },
    )
}
