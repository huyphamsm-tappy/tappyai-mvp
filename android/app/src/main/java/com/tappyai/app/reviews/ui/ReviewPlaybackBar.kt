package com.tappyai.app.reviews.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.tappyai.app.R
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

    /** True while the full-screen landscape view of this clip is open (the surface draws it, the pill's button opens it). */
    var fullscreen by mutableStateOf(false)

    /** Set by the surface while its player lives; null otherwise, so a stale bar can never seek a released player. */
    var player: Player? = null

    /** The in-app YouTube player has no media3 [player]: its surface sets this to seek the web page's player instead. */
    var onSeek: ((Long) -> Unit)? = null

    /** True while the clip is shown whole over a blurred cover (square / landscape), so the dark foot under the page is dropped. */
    var fitted by mutableStateOf(false)

    /** True once YouTube said this video cannot play in an embed: the card then offers the "watch on YouTube" link. */
    var youtubeFailed by mutableStateOf(false)

    fun seekTo(ms: Long) {
        val d = durationMs
        if (d <= 0L) return
        val target = ms.coerceIn(0L, d)
        positionMs = target
        player?.seekTo(target) ?: onSeek?.invoke(target)
    }
}

/** `m:ss` for a position or length in milliseconds. */
internal fun clipClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%d:%02d".format(total / 60, total % 60)
}

internal const val PLAYBACK_BAR_HIDE_MS = 5_000L

/** `m:ss / m:ss` (web `mmss(t) / mmss(d)`). */
internal fun clipTimeLabel(positionMs: Long, durationMs: Long): String = "${clipClock(positionMs)} / ${clipClock(durationMs)}"

/** Width / height above this is fitted whole over a blurred cover; below it (9:16 is 0.5625) the clip fills the page. Same as the web and iOS. */
internal const val FIT_ASPECT_THRESHOLD = 0.62f

/** A size that is not known yet (zero, not a number) keeps filling. */
internal fun shouldFitClip(width: Float, height: Float): Boolean =
    width.isFinite() && height.isFinite() && width > 0f && height > 0f && width / height > FIT_ASPECT_THRESHOLD

/** The one volume level (0..1) the viewer chose, kept for the session and shared by every clip (web `volume`). */
internal object ClipVolume {
    var level by mutableFloatStateOf(1f)
}

/** The volume slider's step (web `step={0.05}`). */
internal const val CLIP_VOLUME_STEP = 0.05f

/** Snaps a slider value to the 0.05 grid inside 0..1. */
internal fun snapClipVolume(v: Float): Float = (Math.round(v.coerceIn(0f, 1f) / CLIP_VOLUME_STEP) * CLIP_VOLUME_STEP).coerceIn(0f, 1f)

/** What the player plays at: the chosen [level] while the clip's sound is on, silence otherwise. */
internal fun clipPlayerVolume(soundOn: Boolean, level: Float): Float = if (soundOn) level.coerceIn(0f, 1f) else 0f

/**
 * Scale (x, y) about the centre that turns the decoder output - which a TextureView stretches to its bounds - back into the
 * clip's own aspect: [crop] fills the view and trims the overflow (the feed), otherwise the whole picture sits inside it
 * with bars (full screen).
 */
internal fun videoFitScale(videoAspect: Float, viewAspect: Float, crop: Boolean): Pair<Float, Float> =
    when {
        videoAspect > viewAspect && crop -> Pair(videoAspect / viewAspect, 1f)
        videoAspect > viewAspect -> Pair(1f, viewAspect / videoAspect)
        crop -> Pair(1f, viewAspect / videoAspect)
        else -> Pair(videoAspect / viewAspect, 1f)
    }

/**
 * The pill under a clip, as on the web (`v3-xp-bar`): play/pause, a draggable scrubber, `m:ss / m:ss`, the speaker with its
 * volume slider, and full screen. It is not always on screen: [shown] comes from [rememberPlaybackBarShown] (it appears when
 * the clip arrives and on any tap, then fades after [PLAYBACK_BAR_HIDE_MS]; a paused clip keeps it).
 */
@Composable
internal fun ReviewPlaybackBar(
    playback: ClipPlayback,
    shown: Boolean,
    paused: Boolean,
    soundHeard: Boolean,
    volume: Float,
    onTogglePause: () -> Unit,
    onToggleSound: () -> Unit,
    onVolume: (Float) -> Unit,
    onInteract: () -> Unit,
    modifier: Modifier = Modifier,
    /** False for the in-app YouTube player, which has no full-screen view of its own. */
    showFullscreen: Boolean = true,
) {
    val duration = playback.durationMs
    if (duration <= 0L) return
    val sliderColors = SliderDefaults.colors(
        thumbColor = Color.White,
        activeTrackColor = Color.White,
        inactiveTrackColor = Color(0x4DFFFFFF),
    )
    AnimatedVisibility(visible = shown, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(Color(0x8C1E1E22), RoundedCornerShape(20.dp))
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(
                icon = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                label = stringResource(R.string.reviews_clip_toggle_play),
                onClick = { onInteract(); onTogglePause() },
            )
            Slider(
                value = playback.positionMs.coerceIn(0L, duration).toFloat(),
                onValueChange = { onInteract(); playback.seekTo(it.toLong()) },
                valueRange = 0f..duration.toFloat(),
                colors = sliderColors,
                modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
            )
            Text(
                clipTimeLabel(playback.positionMs, duration),
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            PillButton(
                icon = if (soundHeard) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                label = stringResource(if (soundHeard) R.string.reviews_clip_mute else R.string.reviews_clip_unmute),
                onClick = { onInteract(); onToggleSound() },
            )
            Slider(
                value = if (soundHeard) volume.coerceIn(0f, 1f) else 0f,
                onValueChange = { onInteract(); onVolume(it) },
                valueRange = 0f..1f,
                steps = 19,
                colors = sliderColors,
                modifier = Modifier.width(60.dp),
            )
            if (showFullscreen) {
                PillButton(
                    icon = Icons.Filled.Fullscreen,
                    label = stringResource(R.string.reviews_clip_fullscreen),
                    onClick = { onInteract(); playback.fullscreen = true },
                )
            }
        }
    }
}

@Composable
private fun PillButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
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
