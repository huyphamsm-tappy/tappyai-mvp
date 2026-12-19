package com.tappyai.app.safety.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tappyai.app.R
import com.tappyai.app.home.HomeV3
import com.tappyai.app.home.V3HomeTheme
import com.tappyai.app.safety.APPEAL_MAX_CHARS
import com.tappyai.app.safety.APPEAL_WINDOW_DAYS
import com.tappyai.app.safety.AppealResult
import com.tappyai.app.safety.ModerationDecisionDto
import com.tappyai.app.safety.ModerationNoticesRepository
import com.tappyai.app.safety.NoticeOutcome
import com.tappyai.app.safety.NoticesLoad
import com.tappyai.app.safety.appealStatusRes
import com.tappyai.app.safety.isValidAppeal
import com.tappyai.app.safety.labelRes
import com.tappyai.app.safety.noticeDate
import com.tappyai.app.safety.ruleGroupRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NoticesUi(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val notices: List<ModerationDecisionDto> = emptyList(),
    val sending: Boolean = false,
    /** A message id of [R.string] to show above the list (appeal sent / failed), or null. */
    val bannerRes: Int? = null,
)

@HiltViewModel
class ModerationNoticesViewModel @Inject constructor(private val repo: ModerationNoticesRepository) : ViewModel() {
    private val _ui = MutableStateFlow(NoticesUi())
    val ui: StateFlow<NoticesUi> = _ui.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            when (val r = repo.load()) {
                is NoticesLoad.Loaded -> _ui.value = _ui.value.copy(loading = false, failed = false, notices = r.notices)
                NoticesLoad.Failed -> _ui.value = _ui.value.copy(loading = false, failed = true)
            }
        }
    }

    /** Returns true when the appeal was filed (the card then closes its editor). */
    suspend fun appeal(id: String, message: String): Boolean {
        _ui.value = _ui.value.copy(sending = true)
        val ok = repo.appeal(id, message) == AppealResult.Sent
        _ui.value = _ui.value.copy(sending = false, bannerRes = if (ok) R.string.notices_appeal_sent else R.string.notices_appeal_failed)
        if (ok) load()
        return ok
    }
}

/**
 * Settings → Thông báo kiểm duyệt: what was decided about the person's own content and the one appeal each decision gets
 * (Play UGC policy / App Review 1.2: an appeal path inside the app). Reached only while `p8.moderationNotices` is on.
 */
@Composable
fun ModerationNoticesScreen(onBack: () -> Unit, viewModel: ModerationNoticesViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    ModerationNoticesContent(ui = ui, onBack = onBack, onAppeal = { id, text -> viewModel.appeal(id, text) }, scopeLaunch = { scope.launch { it() } })
}

@Composable
fun ModerationNoticesContent(
    ui: NoticesUi,
    onBack: () -> Unit,
    onAppeal: suspend (String, String) -> Boolean,
    scopeLaunch: (suspend () -> Unit) -> Unit,
) {
    var appealing by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    V3HomeTheme {
        Surface(color = HomeV3.Background, contentColor = HomeV3.OnSurface, modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) }
                    Text(stringResource(R.string.notices_title), style = MaterialTheme.typography.titleLarge)
                }
                LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Text(stringResource(R.string.notices_intro, APPEAL_WINDOW_DAYS), style = MaterialTheme.typography.bodyMedium)
                    }
                    ui.bannerRes?.let { item { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) } }
                    when {
                        ui.loading -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                        ui.failed -> item { Text(stringResource(R.string.notices_error), color = MaterialTheme.colorScheme.error) }
                        ui.notices.isEmpty() -> item { Text(stringResource(R.string.notices_empty), style = MaterialTheme.typography.bodyLarge) }
                        else -> items(ui.notices, key = { it.id }) { n ->
                            NoticeCard(
                                n = n,
                                editing = appealing == n.id,
                                text = text,
                                sending = ui.sending,
                                onText = { text = it.take(APPEAL_MAX_CHARS) },
                                onStart = { appealing = n.id; text = "" },
                                onSend = {
                                    scopeLaunch {
                                        if (onAppeal(n.id, text)) { appealing = null; text = "" }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeCard(
    n: ModerationDecisionDto,
    editing: Boolean,
    text: String,
    sending: Boolean,
    onText: (String) -> Unit,
    onStart: () -> Unit,
    onSend: () -> Unit,
) {
    val outcome = NoticeOutcome.fromWire(n.outcome)
    Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(noticeDate(n.createdAt), style = MaterialTheme.typography.labelMedium)
            val rule = ruleGroupRes(n.ruleGroup)?.let { stringResource(it) } ?: n.ruleGroup
            Text(stringResource(R.string.notices_rule) + ": " + rule, style = MaterialTheme.typography.titleSmall)
            Text(
                if (outcome == NoticeOutcome.Restricted) stringResource(R.string.notices_outcome_restricted, n.restrictDays ?: 0)
                else stringResource(outcome.labelRes()),
                style = MaterialTheme.typography.bodyMedium,
            )
            n.strikeExpiresAt?.takeIf { it.isNotBlank() }?.let {
                Text(stringResource(R.string.notices_strike_until, noticeDate(it)), style = MaterialTheme.typography.labelMedium)
            }
            val statusRes = appealStatusRes(n.appeal?.status)
            when {
                statusRes != null -> Text(stringResource(statusRes), style = MaterialTheme.typography.bodyMedium)
                n.appeal != null -> Text(stringResource(R.string.notices_appeal_pending), style = MaterialTheme.typography.bodyMedium)
                !n.canAppeal -> Text(stringResource(R.string.notices_appeal_closed), style = MaterialTheme.typography.bodyMedium)
                editing -> {
                    Text(stringResource(R.string.notices_appeal_label), style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(value = text, onValueChange = onText, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Button(onClick = onSend, enabled = isValidAppeal(text) && !sending) { Text(stringResource(R.string.notices_appeal_send)) }
                }
                else -> OutlinedButton(onClick = onStart) { Text(stringResource(R.string.notices_appeal_cta)) }
            }
        }
    }
}
