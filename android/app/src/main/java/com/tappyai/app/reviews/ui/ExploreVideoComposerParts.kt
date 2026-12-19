package com.tappyai.app.reviews.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.app.reviews.video.UploadFailure
import com.tappyai.app.reviews.video.VideoPhase

private val Blue = Color(0xFF93C5FD)
private val Green = Color(0xFF6EE7B7)
private val Amber = Color(0xFFFCD34D)
private val Red = Color(0xFFFCA5A5)

/** The Explore video's status line: "Đang xử lý" / "Đang chờ duyệt" / "Sẵn sàng đăng" / neutral refusal, plus its actions. */
@Composable
internal fun ExploreStatusRow(explore: ExploreVideoUi, onRemove: () -> Unit, onOpenOverlayEditor: () -> Unit, onRetry: () -> Unit) {
    val phase = explore.phase ?: return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (phase == VideoPhase.Processing && !explore.timedOut) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Blue)
                Spacer(Modifier.width(8.dp))
            }
            val text = if (explore.timedOut) stringResource(R.string.explore_video_timeout) else stringResource(phase.label)
            val color = when (phase) {
                VideoPhase.Processing -> Blue
                VideoPhase.PendingReview -> Amber
                VideoPhase.Ready, VideoPhase.Published -> Green
                VideoPhase.Rejected -> Red
            }
            Text(text, color = color, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.reviews_composer_video_remove), color = Red, fontSize = 13.sp, modifier = Modifier.clickable(onClick = onRemove))
        }
        if (explore.timedOut) {
            Text(stringResource(R.string.explore_video_retry), color = Blue, fontSize = 13.sp, modifier = Modifier.clickable(onClick = onRetry))
        }
        if (explore.canEditText) {
            Text(stringResource(R.string.explore_video_overlay_open), color = Green, fontSize = 13.sp, modifier = Modifier.clickable(onClick = onOpenOverlayEditor))
        }
    }
}

/** A clear message for the failure; "Thử lại" only where retrying the same file makes sense, otherwise "Chọn video khác". */
@Composable
internal fun ExploreFailureRow(failure: UploadFailure, onRetry: () -> Unit, onPickAnother: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(failure.message), color = Red, fontSize = 13.sp)
        // 403 ai_consent_required: a different gate from the clip conditions. The AI consent sheet opens from here; agree sends the SAME clip again.
        if (failure == UploadFailure.AiConsentRefused) {
            var consentOpen by remember { mutableStateOf(true) }
            Text(stringResource(R.string.ai_consent_open_cta), color = Blue, fontSize = 13.sp, modifier = Modifier.clickable { consentOpen = true })
            if (consentOpen) {
                com.tappyai.app.consent.AiConsentDialog(onDecided = { granted -> consentOpen = false; if (granted) onRetry() })
            }
        }
        when (failure.retry) {
            UploadFailure.Retry.Again -> Text(stringResource(R.string.explore_video_retry), color = Blue, fontSize = 13.sp, modifier = Modifier.clickable(onClick = onRetry))
            UploadFailure.Retry.PickNew -> Text(stringResource(R.string.reviews_composer_video_pick), color = Blue, fontSize = 13.sp, modifier = Modifier.clickable(onClick = onPickAnother))
            UploadFailure.Retry.None -> Unit
        }
    }
}
