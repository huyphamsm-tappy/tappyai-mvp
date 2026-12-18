package com.tappyai.app.reviews.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.platform.LocalContext
import com.tappyai.app.reviews.data.ClipMuteStore
import com.tappyai.app.reviews.data.ReviewSourceType
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Download
import com.tappyai.app.reviews.video.ExploreVideoDownloadDialog
import com.tappyai.app.reviews.video.VideoGallerySaver
import com.tappyai.app.reviews.video.videoAssetIdFromManifestUrl
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.app.explore.ExploreV3
import com.tappyai.app.explore.compactCount
import com.tappyai.app.reviews.data.Review
import com.tappyai.app.reviews.data.ReviewContentType
import com.tappyai.app.reviews.data.SEED_REVIEWS
import com.tappyai.app.reviews.data.isShareOnlyName
import com.tappyai.core.designsystem.component.TappyAvatar
import com.tappyai.core.designsystem.component.TappyAvatarSize
import com.tappyai.core.designsystem.component.TappyImage
import com.tappyai.core.designsystem.theme.TappyMinTouchTarget
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay

// -- Review always-dark palette --------------------------------------------------
private val ReviewBackground = Color(0xFF000000)
private val ReviewBackgroundGradient = Color(0xFF1F2937)
private val ReviewTextPrimary = Color(0xFFFFFFFF)
private val ReviewIconMuted = Color(0xCCFFFFFF)
private val ReviewLabelColor = Color(0xFFFFFFFF)
private val ReviewGradientTop = Color(0x99000000)
private val ReviewGradientBottom = Color(0x99000000)
private val LikeRed = Color(0xFFFE2C55)
private val SaveAmber = Color(0xFFFBBF24)

@Composable
fun ReviewCard(
    review: Review,
    isMe: Boolean,
    onLike: () -> Unit,
    onSave: () -> Unit,
    onComment: () -> Unit,
    onShare: () -> Unit,
    onAvatarClick: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
    /** "Báo cáo" in the rail's menu on SOMEONE ELSE's post (Play UGC policy). Null hides it. */
    onReport: (() -> Unit)? = null,
    /** "Chặn người dùng" in the same menu — non-null only when the server supports blocking. */
    onBlockAuthor: (() -> Unit)? = null,
    /**
     * ✦ Hỏi Tappy (reference design): opens Chat pre-filled with a question about THIS clip —
     * the web's `/chat?q=` bridge (`bridge.promptEntity`, AskTappyButton.tsx). Null hides it.
     */
    onAskTappy: (() -> Unit)? = null,
    /**
     * The rail avatar's "+" badge: follow / unfollow this post's author directly, staying on the
     * clip (`POST /api/users/{id}/follow`). Null hides the badge (Detail, previews).
     */
    onFollow: (() -> Unit)? = null,
    /**
     * The like COUNT's own tap (web `LikeListSheet`, 2026-09-17): who those people are. It is the
     * number's control, never the heart's — the heart stays [onLike]. Null leaves the count inert.
     */
    onOpenLikes: (() -> Unit)? = null,
    /** Space kept free under the rail and the caption (0 now: the feed sits above the standard tab bar, as on iOS). */
    bottomClearance: Dp = 0.dp,
    /** Unused since the speaker moved into the playback pill (kept so callers and the feed layout pin stay as they are). */
    soundTopOffset: Dp = 16.dp,
    // Feed video playback: [active] is true only for the current pager page (drives autoplay);
    // [audioUnlocked] follows the feed's first-tap audio permission; [onVideoDuration] reports the
    // clip length (seconds) for watch analytics; [onRequestAudioUnlock] fires on a tap of the clip.
    active: Boolean = false,
    audioUnlocked: Boolean = false,
    onVideoDuration: (Float) -> Unit = {},
    onRequestAudioUnlock: () -> Unit = {},
) {
    // Feed gestures (mirrors the web Post gesture layer): single-tap toggles play/pause (and unlocks
    // audio on first tap), double-tap likes + shows a center heart-pop burst. Reset per review so a
    // recycled pager page doesn't inherit the previous clip's paused/burst state.
    var paused by remember(review.id) { mutableStateOf(false) }
    var heartBurstKey by remember(review.id) { mutableIntStateOf(0) }
    // The viewer's own mute for THIS clip (speaker button), remembered on the device — never the whole
    // feed (web owner decision 2026-11-26). Only clips this app plays itself have a sound to turn off.
    val context = LocalContext.current
    val hasOwnSound = review.contentType == ReviewContentType.Video && review.mediaUrl != null &&
        (review.sourceType == null || review.sourceType == ReviewSourceType.Upload)
    var clipMuted by remember(review.id) { mutableStateOf(hasOwnSound && ClipMuteStore.isMuted(context, review.mediaUrl)) }
    // The clip's clock, shared with the scrubber pill below (it stays empty for photos and link clips, so no bar appears for them).
    val playback = remember(review.id) { ClipPlayback() }
    // What is actually heard: the feed's permission AND this clip not muted (the pill's speaker icon and slider follow it).
    val soundHeard = audioUnlocked && !clipMuted
    val (barShown, revealBar) = rememberPlaybackBarShown(trigger = paused, paused = paused, active = active)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ReviewBackground),
    ) {
        ReviewMediaBackground(
            review = review,
            active = active,
            // A tap never un-mutes a clip the viewer silenced: sound = the feed's permission AND this clip not muted.
            audioUnlocked = audioUnlocked && !clipMuted,
            paused = paused,
            playback = playback,
            volume = ClipVolume.level,
            onVideoDuration = onVideoDuration,
            onRequestAudioUnlock = onRequestAudioUnlock,
        )

        // Tap/double-tap layer. Sits above the media but below the action rail/overflow (composed
        // after), so the rail's own buttons still receive their taps. detectTapGestures passes drag
        // events through, so the vertical pager and photo carousel underneath keep working.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(review.id, audioUnlocked, clipMuted) {
                    detectTapGestures(
                        onTap = {
                            // iOS `unlockSoundNow`: a tap on a clip whose sound is still off (feed not yet
                            // unlocked, viewer has not muted it) turns the sound on and never pauses.
                            val soundWasOff = (hasOwnSound || review.sourceType == ReviewSourceType.YouTube) && !audioUnlocked && !clipMuted
                            onRequestAudioUnlock()
                            if (!soundWasOff) paused = !paused
                        },
                        onDoubleTap = {
                            if (!review.likedByMe) onLike()
                            heartBurstKey++
                        },
                    )
                },
        )

        if (paused && review.contentType == ReviewContentType.Video) {
            // Circular badge (web: bg-white/20 rounded-full + solid white play icon) so the pause
            // indicator stays visible over bright video frames; sized as the V3 mockup draws it.
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
            }
        }

        HeartBurst(triggerKey = heartBurstKey, modifier = Modifier.align(Alignment.Center))

        // A YouTube clip plays in the app, but some videos forbid embedding and YouTube then says nothing (a frozen picture):
        // this link is always there, above the tap layer, so there is always a way to watch it.
        // Only the fallback: shown once the in-app player has said it cannot play this video, not on top of a working player.
        if (review.sourceType == ReviewSourceType.YouTube && playback.youtubeFailed) {
            val ytUrl = review.sourceUrl ?: review.mediaUrl
            if (ytUrl != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomClearance + 210.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable { com.tappyai.app.openSafeWebUrl(context, ytUrl) } // UGC address: gated
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.reviews_watch_on_youtube), color = Color.White)
                }
            }
        }

        // Playback pill in the 32 dp under the info row, above the tap layer so touching it never toggles pause.
        ReviewPlaybackBar(
            playback = playback,
            shown = barShown,
            paused = paused,
            soundHeard = soundHeard,
            volume = ClipVolume.level,
            onTogglePause = { paused = !paused },
            // The icon shows what is actually heard. While the feed's sound is still locked the clip is silent,
            // so one tap must turn sound ON (not "mute" an already silent clip).
            onToggleSound = {
                if (!audioUnlocked) {
                    clipMuted = false
                    ClipMuteStore.setMuted(context, review.mediaUrl, false)
                    onRequestAudioUnlock()
                } else {
                    clipMuted = !clipMuted
                    ClipMuteStore.setMuted(context, review.mediaUrl, clipMuted)
                }
            },
            // Dragging up from 0 turns the sound on; dragging to 0 mutes this clip (the level itself is kept).
            onVolume = { raw ->
                val level = snapClipVolume(raw)
                if (level <= 0f) {
                    clipMuted = true
                    ClipMuteStore.setMuted(context, review.mediaUrl, true)
                } else {
                    ClipVolume.level = level
                    if (clipMuted || !audioUnlocked) {
                        clipMuted = false
                        ClipMuteStore.setMuted(context, review.mediaUrl, false)
                        onRequestAudioUnlock()
                    }
                }
            },
            onInteract = revealBar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // 14 dp of air under the pill: it floats above the dock like the web's strip instead of lying on it
                .padding(start = 16.dp, end = 16.dp, bottom = bottomClearance + 14.dp),
            showFullscreen = review.sourceType != ReviewSourceType.YouTube,
        )

        // Reference design ("TappyAI — Immersive AI Discovery"): everything floats over the
        // full-bleed video. The rail hugs the right edge and ends above the dock; the creator
        // block sits bottom-left at the same baseline; the content block (place pill, title,
        // description) sits above the creator block, left, mid-lower screen.
        // Explore video: the author can download their own processed clip (MP4 with the text and a watermark) into the gallery.
        val exploreAssetId = remember(review.mediaUrl) { videoAssetIdFromManifestUrl(review.mediaUrl) }
        var downloadOpen by remember(review.id) { mutableStateOf(false) }
        if (downloadOpen && exploreAssetId != null) ExploreVideoDownloadDialog(exploreAssetId, onDismiss = { downloadOpen = false })
        // iOS `ReviewPostView.contentOverlay`: ONE row at the bottom (16 dp sides, 32 dp up), 12 dp between its two columns -
        // the creator / place / rating / caption / ⋯ column on the left, the plain-icon rail on the right.
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = bottomClearance + 46.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            ReviewInfoColumn(
                review = review,
                isMe = isMe,
                onAuthorClick = onAvatarClick,
                onFollow = onFollow,
                onDownload = if (isMe && exploreAssetId != null && VideoGallerySaver.isSupported()) ({ downloadOpen = true }) else null,
                onDelete = onDelete,
                onHide = onHide,
                onReport = onReport,
                onBlockAuthor = onBlockAuthor,
                modifier = Modifier.weight(1f),
            )
            ReviewActionRail(
                review = review,
                onLike = onLike,
                onOpenLikes = onOpenLikes,
                onComment = onComment,
                onAskTappy = onAskTappy,
                onShare = onShare,
                onSave = onSave,
                repost = rememberRepostRail(review.id, isMe),
            )
        }

        // The clip's speaker no longer floats top-right: it lives in the playback pill above (web `v3-xp-bar`), next to the volume slider.
    }
}

@Composable
private fun ReviewMediaBackground(
    review: Review,
    active: Boolean,
    audioUnlocked: Boolean,
    paused: Boolean,
    playback: ClipPlayback,
    volume: Float,
    onVideoDuration: (Float) -> Unit,
    onRequestAudioUnlock: () -> Unit,
) {
    val videoUrl = review.mediaUrl
    Box(modifier = Modifier.fillMaxSize()) {
        when {
            review.contentType == ReviewContentType.Video && videoUrl != null -> {
                ReviewFeedVideo(
                    mediaUrl = videoUrl,
                    thumbnail = review.thumbnail,
                    sourceType = review.sourceType,
                    sourceUrl = review.sourceUrl,
                    active = active,
                    audioUnlocked = audioUnlocked,
                    paused = paused,
                    playback = playback,
                    volume = volume,
                    onDuration = onVideoDuration,
                    onRequestAudioUnlock = onRequestAudioUnlock,
                )
            }
            review.contentType == ReviewContentType.Video -> {
                ReviewVideoPlaceholder(thumbnail = review.thumbnail)
            }
            !review.photos.isNullOrEmpty() -> {
                if (review.photos.size == 1) {
                    TappyImage(
                        url = review.photos[0],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    ReviewPhotoCarousel(
                        photos = review.photos,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(ReviewBackgroundGradient, ReviewBackground),
                                start = Offset(0f, 0f),
                                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                            ),
                        ),
                )
            }
        }

        // iOS `gradientOverlay`: clear -> black 70 %, the bottom 300 dp only; nothing at the top.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(300.dp)
                // a fitted clip already sits on a dark blurred cover: no extra dark foot
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000))), alpha = if (playback.fitted) 0f else 1f),
        )
    }
}

/**
 * Center heart-pop burst shown on a double-tap like — mirrors the web's `animate-heart-pop`
 * (`heartPop` keyframes: scale 0.8→1.3→1.0 while fading in, then fade out; ~0.7s total). Composed
 * unconditionally (Animatable/effect are stable); the icon only draws while the burst is visible.
 */
@Composable
private fun HeartBurst(triggerKey: Int, modifier: Modifier = Modifier) {
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(triggerKey) {
        if (triggerKey == 0) return@LaunchedEffect
        alpha.snapTo(1f)
        scale.snapTo(0.8f)
        scale.animateTo(1.3f, animationSpec = tween(150))
        scale.animateTo(1.0f, animationSpec = tween(180))
        delay(200)
        alpha.animateTo(0f, animationSpec = tween(220))
    }
    if (alpha.value > 0f) {
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = null,
            tint = LikeRed,
            modifier = modifier
                .size(112.dp)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                },
        )
    }
}

@Composable
private fun ReviewVideoPlaceholder(thumbnail: String?) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        if (thumbnail != null) {
            TappyImage(
                url = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ReviewBackground),
            )
        }
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = ReviewIconMuted,
            modifier = Modifier.size(64.dp),
        )
    }
}

// -- Previews: one per review type -----------------------------------------------

@Preview(showBackground = true, backgroundColor = 0xFF000000, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewCardSinglePhotoPreview() {
    ReviewCard(
        review = SEED_REVIEWS[2],
        isMe = false,
        onLike = {}, onSave = {}, onComment = {}, onShare = {},
        onAvatarClick = {}, onDelete = {}, onHide = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF000000, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewCardCarouselPreview() {
    ReviewCard(
        review = SEED_REVIEWS[0],
        isMe = false,
        onLike = {}, onSave = {}, onComment = {}, onShare = {},
        onAvatarClick = {}, onDelete = {}, onHide = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF000000, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewCardVideoPreview() {
    ReviewCard(
        review = SEED_REVIEWS[1],
        isMe = false,
        onLike = {}, onSave = {}, onComment = {}, onShare = {},
        onAvatarClick = {}, onDelete = {}, onHide = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF000000, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewCardTextOnlyPreview() {
    ReviewCard(
        review = SEED_REVIEWS[3],
        isMe = true,
        onLike = {}, onSave = {}, onComment = {}, onShare = {},
        onAvatarClick = {}, onDelete = {}, onHide = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF000000, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewCardShareOnlyPreview() {
    ReviewCard(
        review = SEED_REVIEWS[7],
        isMe = false,
        onLike = {}, onSave = {}, onComment = {}, onShare = {},
        onAvatarClick = {}, onDelete = {}, onHide = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF000000, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewCardMusicPreview() {
    ReviewCard(
        review = SEED_REVIEWS[6],
        isMe = false,
        onLike = {}, onSave = {}, onComment = {}, onShare = {},
        onAvatarClick = {}, onDelete = {}, onHide = {},
    )
}
