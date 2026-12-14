package com.tappyai.app.reviews.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.delay

/**
 * What the feed card shares with the clip's player: its clock and the player to seek. The surface fills it in
 * (position, length, player); [ReviewPlaybackBar] reads it and drives the seek. Presentation only — pause stays with
 * the card's tap layer and the sound with the clip's own speaker button.
 */
internal class ClipPlayback {
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)

    /** Set by the surface while its player lives; null otherwise, so a stale bar can never seek a released player. */
    var player: Player? = null

    fun seekTo(ms: Long) {
        val d = durationMs
        if (d <= 0L) return
        val target = ms.coerceIn(0L, d)
        positionMs = target
        player?.seekTo(target)
    }
}

/** `m:ss` for a position or length in milliseconds. */
internal fun clipClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%d:%02d".format(total / 60, total % 60)
}

internal const val PLAYBACK_BAR_HIDE_MS = 5_000L

/**
 * The iOS-Photos-style pill under a clip: time, a draggable scrubber, length. It is not always on screen: [shown] comes from
 * [rememberPlaybackBarShown] (it appears when the clip arrives and on any tap, then fades after [PLAYBACK_BAR_HIDE_MS];
 * a paused clip keeps it).
 */
@Composable
internal fun ReviewPlaybackBar(
    playback: ClipPlayback,
    shown: Boolean,
    onInteract: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val duration = playback.durationMs
    if (duration <= 0L) return
    AnimatedVisibility(visible = shown, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .background(Color(0x8C1E1E22), RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(clipClock(playback.positionMs), color = Color.White, fontSize = 12.sp, modifier = Modifier.width(34.dp))
            Slider(
                value = playback.positionMs.coerceIn(0L, duration).toFloat(),
                onValueChange = { onInteract(); playback.seekTo(it.toLong()) },
                valueRange = 0f..duration.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color(0x4DFFFFFF),
                ),
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            )
            Text(clipClock(duration), color = Color.White, fontSize = 12.sp, modifier = Modifier.width(34.dp))
        }
    }
}

/** True while the bar should be up: after [trigger] changes it shows for [PLAYBACK_BAR_HIDE_MS], and always while [paused]. */
@Composable
internal fun rememberPlaybackBarShown(trigger: Any?, paused: Boolean, active: Boolean): Pair<Boolean, () -> Unit> {
    var bump by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(trigger, bump, active) {
        if (!active) { shown = false; return@LaunchedEffect }
        shown = true
        delay(PLAYBACK_BAR_HIDE_MS)
        shown = false
    }
    return Pair(shown || paused) { bump++ }
}
