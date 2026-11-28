package com.tappyai.app.reviews.ui

import android.content.Intent
import android.graphics.Matrix
import android.net.Uri
import android.view.TextureView
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.res.stringResource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.tappyai.app.R
import com.tappyai.app.reviews.video.ExploreVideoEntryPoint
import com.tappyai.app.reviews.video.PlaybackAccess
import com.tappyai.app.reviews.video.isHlsUrl
import com.tappyai.app.reviews.video.overlay.OverlayCanvas
import com.tappyai.app.reviews.video.overlay.OverlayDoc
import com.tappyai.app.reviews.video.playbackAccessFor
import com.tappyai.app.reviews.video.playbackRequestProperties
import com.tappyai.app.reviews.video.refreshDelayMs
import com.tappyai.app.reviews.video.videoAssetIdFromManifestUrl
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import com.tappyai.app.reviews.data.ReviewSourceType
import com.tappyai.core.designsystem.component.TappyImage

/**
 * The feed's video surface. Dispatches by source type, mirroring the web VideoPlayer's three lanes:
 *  - upload  → real ExoPlayer playback ([ReviewUploadVideoSurface])
 *  - youtube → muted autoplay embed in a WebView (matches the web's `<iframe>`), only while [active]
 *  - tiktok/facebook → thumbnail + a play control that opens the clip in the external app/browser
 *
 * Playback is driven purely by [active] (the feed's current pager page), exactly like the web which
 * drives from its active-slide flag rather than a per-view visibility observer.
 */
@Composable
internal fun ReviewFeedVideo(
    mediaUrl: String,
    thumbnail: String?,
    sourceType: ReviewSourceType?,
    sourceUrl: String?,
    active: Boolean,
    audioUnlocked: Boolean,
    paused: Boolean,
    onDuration: (Float) -> Unit,
    onRequestAudioUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (sourceType) {
        ReviewSourceType.YouTube -> ReviewYouTubeSurface(mediaUrl, thumbnail, active, modifier)
        ReviewSourceType.TikTok, ReviewSourceType.Facebook ->
            ReviewExternalClipPreview(thumbnail, sourceUrl, modifier)
        // Explore video (server-side transcode): an `.m3u8` manifest plays through the HLS path; every older MP4 clip is untouched.
        else -> if (isHlsUrl(mediaUrl)) {
            ReviewHlsVideoSurface(mediaUrl, thumbnail, active, audioUnlocked, paused, onDuration, modifier)
        } else {
            ReviewUploadVideoSurface(mediaUrl, thumbnail, active, audioUnlocked, paused, onDuration, modifier)
        }
    }
}

/**
 * Explore-video playback (contract §5): `POST /api/video/playback/{assetId}` {"client":"native"} gives a signed CDN cookie that
 * must ride on EVERY manifest/playlist/segment request (the data source's default request properties); it is renewed at ~80 %
 * of its TTL while the page is active. 404 means "do not play" (poster + a short note, nothing else); the answer's `overlay`
 * doc, when it validates, is drawn over the picture with the same geometry the editor uses.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun ReviewHlsVideoSurface(
    url: String,
    thumbnail: String?,
    active: Boolean,
    audioUnlocked: Boolean,
    paused: Boolean,
    onDuration: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val assetId = remember(url) { videoAssetIdFromManifestUrl(url) }
    val remote = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, ExploreVideoEntryPoint::class.java).remote()
    }
    var access by remember(url) { mutableStateOf<PlaybackAccess>(PlaybackAccess.Loading) }
    val httpFactory = remember(url) { DefaultHttpDataSource.Factory() }

    // Ask while this page is the active one; renew at 80 % of the TTL. Leaving the page cancels the loop.
    LaunchedEffect(assetId, active) {
        if (!active) return@LaunchedEffect
        if (assetId == null) { access = PlaybackAccess.NotAvailable; return@LaunchedEffect }
        while (true) {
            val next = try {
                playbackAccessFor(remote.playback(assetId))
            } catch (e: java.io.IOException) {
                PlaybackAccess.Failed
            }
            when (next) {
                is PlaybackAccess.Granted -> {
                    httpFactory.setDefaultRequestProperties(playbackRequestProperties(next.grant))
                    access = next
                    delay(refreshDelayMs(next.grant.ttlSeconds))
                }
                is PlaybackAccess.NotAvailable -> { access = next; return@LaunchedEffect }
                else -> {
                    // A failed renewal must not kill a stream that is playing: keep the old grant and try again shortly.
                    if (access !is PlaybackAccess.Granted) { access = next; return@LaunchedEffect }
                    delay(10_000)
                }
            }
        }
    }

    val granted = access as? PlaybackAccess.Granted
    if (granted == null) {
        Box(modifier = modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            if (thumbnail != null) TappyImage(url = thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            when (access) {
                is PlaybackAccess.NotAvailable -> Text(stringResource(R.string.explore_video_playback_unavailable), color = Color.White)
                is PlaybackAccess.Failed -> Text(stringResource(R.string.explore_video_playback_failed), color = Color.White)
                else -> Unit
            }
        }
        return
    }
    val manifestUrl = granted.grant.manifestUrl
    val player = remember(manifestUrl) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 1f
            setMediaSource(HlsMediaSource.Factory(httpFactory).createMediaSource(MediaItem.fromUri(manifestUrl)))
            prepare()
        }
    }
    ReviewExoSurface(player, thumbnail, active, audioUnlocked, paused, onDuration, granted.grant.overlay, modifier)
}

/**
 * Native-upload video: ExoPlayer rendering onto a TextureView (not a SurfaceView — a SurfaceView owns
 * a separate window that z-orders above the Compose content, hiding the feed's action rail, caption,
 * pause badge and heart-burst overlays; TextureView composites inside the view tree so overlays draw
 * on top, matching the web's `<video>` + absolutely-positioned overlays). Autoplays WITH sound when
 * [active] and not [paused], loops. Unlike a browser `<video>`, ExoPlayer has no muted-until-gesture
 * autoplay restriction, so audio is on from the first frame ([audioUnlocked] defaults true) — the
 * user never has to tap to hear it. [audioUnlocked] is what the card passes: the feed's permission AND
 * this clip not muted by the viewer's speaker button ([com.tappyai.app.reviews.data.ClipMuteStore],
 * one clip at a time, remembered on the device) — a tap never un-mutes a muted clip. Taps (play/pause toggle) are handled by the feed card's gesture
 * layer (see ReviewCard), which drives [paused]. Reports the clip duration in seconds via
 * [onDuration] once ExoPlayer reaches READY, for the feed's completion-rate analytics.
 */
@Composable
private fun ReviewUploadVideoSurface(
    url: String,
    thumbnail: String?,
    active: Boolean,
    audioUnlocked: Boolean,
    paused: Boolean,
    onDuration: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 1f
            setMediaItem(MediaItem.fromUri(url))
            prepare()
        }
    }
    ReviewExoSurface(player, thumbnail, active, audioUnlocked, paused, onDuration, null, modifier)
}

/**
 * The shared rendering of a prepared [player] (MP4 and HLS alike): poster until the first frame, centre-cropped TextureView,
 * play/pause and volume from the feed flags, duration report, and — when [overlay] is given — the text layers drawn over the
 * frame at the player's current position.
 */
@Composable
private fun ReviewExoSurface(
    player: ExoPlayer,
    thumbnail: String?,
    active: Boolean,
    audioUnlocked: Boolean,
    paused: Boolean,
    onDuration: (Float) -> Unit,
    overlay: OverlayDoc?,
    modifier: Modifier = Modifier,
) {
    val url = player
    // U08 — the poster frame, shown until ExoPlayer produces its first frame.
    //
    // This surface used to render the TextureView alone. A TextureView has nothing in it until the
    // player has buffered enough to decode, so the FIRST slide of Explore — the app's primary
    // visual surface — was solid black for as long as the clip took to start. Measured on a real
    // device over WiFi with a 134 ms RTT: about ten seconds.
    //
    // 🔑 Nothing had to be fetched to fix it. `thumbnail` was already being passed into this file
    // and already used by the YouTube and TikTok/Facebook branches; the native-upload branch was
    // the one that ignored it. The feed serves a thumbnail distinct from the video for every clip.
    var firstFrameRendered by remember(url) { mutableStateOf(false) }
    // The clip's real size, for the centre-crop transform (see applyCenterCrop). A raw TextureView
    // stretches the decoder output to its bounds; the transform restores the aspect and crops, so
    // a 9:16 clip fills the full-bleed page edge to edge instead of being distorted (reference
    // design 2026-09-13: the video is the canvas).
    var videoSize by remember(url) { mutableStateOf<VideoSize?>(null) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val durMs = player.duration
                    if (durMs > 0) onDuration(durMs / 1000f)
                }
            }

            // 🚨 `onRenderedFirstFrame`, not STATE_READY. READY means "enough is buffered to
            // start"; the TextureView can still be blank at that moment, and crossing the poster
            // off then reintroduces a shorter version of the same black flash. This callback fires
            // when a frame is actually on screen, which is exactly when the poster is redundant.
            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                videoSize = size
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    // Active (current pager page) and the user's pause toggle drive play/pause; volume follows the
    // feed-level audio flag, which defaults on so autoplay has sound immediately.
    LaunchedEffect(active, audioUnlocked, paused) {
        player.volume = if (audioUnlocked) 1f else 0f
        if (active && !paused) player.play() else player.pause()
    }
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        // Poster first, player on top. Drawn UNDER rather than instead of, so there is no swap and
        // therefore no flash between the two.
        if (!firstFrameRendered && thumbnail != null) {
            TappyImage(
                url = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { view ->
                    player.setVideoTextureView(view)
                    // Re-crop whenever the view's own bounds change (page size, insets).
                    view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> (v as TextureView).applyCenterCrop(videoSize) }
                }
            },
            update = { view -> view.applyCenterCrop(videoSize) },
            modifier = Modifier.fillMaxSize(),
        )
        // Explore video text: the same normalised geometry as the editor, over the centre-cropped picture. The text is the
        // validated `overlay.doc` of the playback answer; an invalid doc never reaches here (no text, the video still plays).
        val vs = videoSize
        if (overlay != null && vs != null && vs.width > 0 && vs.height > 0) {
            var positionMs by remember(player) { mutableLongStateOf(0L) }
            LaunchedEffect(player, active) {
                while (active) {
                    positionMs = player.currentPosition
                    delay(100)
                }
            }
            val pixelAspect = vs.pixelWidthHeightRatio.takeIf { it > 0f } ?: 1f
            OverlayCanvas(overlay, positionMs, (vs.width * pixelAspect).toInt(), vs.height, crop = true, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * Centre-crop the decoder output inside this view. MediaCodec fills a TextureView's surface
 * regardless of aspect, so a 9:16 clip in a taller page was stretched; scaling the short axis up
 * by the aspect mismatch (about the centre) restores the picture and crops the overflow — what
 * `PlayerView`'s `RESIZE_MODE_ZOOM` does, without adding the media3-ui dependency here.
 */
private fun TextureView.applyCenterCrop(video: VideoSize?) {
    val vw = video?.width ?: return
    val vh = video.height
    if (vw <= 0 || vh <= 0 || width <= 0 || height <= 0) return
    val pixelAspect = video.pixelWidthHeightRatio.takeIf { it > 0f } ?: 1f
    val videoAspect = vw * pixelAspect / vh.toFloat()
    val viewAspect = width / height.toFloat()
    val matrix = Matrix()
    if (videoAspect > viewAspect) {
        matrix.setScale(videoAspect / viewAspect, 1f, width / 2f, height / 2f)
    } else {
        matrix.setScale(1f, viewAspect / videoAspect, width / 2f, height / 2f)
    }
    setTransform(matrix)
}

/** YouTube embed — a muted, looping, controls-less autoplay iframe in a WebView, mounted only while
 *  [active] (off-screen shows the thumbnail), matching the web's in-view-only iframe. */
@Composable
private fun ReviewYouTubeSurface(
    mediaUrl: String,
    thumbnail: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val videoId = remember(mediaUrl) { extractYoutubeId(mediaUrl) }
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (active && videoId != null) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewClient = WebViewClient()
                        @Suppress("SetJavaScriptEnabled")
                        settings.javaScriptEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        setBackgroundColor(android.graphics.Color.BLACK)
                        loadData(youtubeEmbedHtml(videoId), "text/html", "utf-8")
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (thumbnail != null) {
            TappyImage(
                url = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** TikTok/Facebook: no in-app playback (parity with the web) — thumbnail + a play control that opens
 *  the source URL in the external app or browser. */
@Composable
private fun ReviewExternalClipPreview(
    thumbnail: String?,
    sourceUrl: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(
        modifier = modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (thumbnail != null) {
            TappyImage(
                url = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (sourceUrl != null) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF))
                    .clickable {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sourceUrl))) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}

private fun youtubeEmbedHtml(videoId: String): String =
    "<html><body style=\"margin:0;background:#000\">" +
        "<iframe width=\"100%\" height=\"100%\" frameborder=\"0\" allow=\"autoplay; encrypted-media\" " +
        "src=\"https://www.youtube.com/embed/$videoId?autoplay=1&mute=1&playsinline=1&loop=1&playlist=$videoId&controls=0&modestbranding=1\">" +
        "</iframe></body></html>"

/**
 * Mirrors the web's `extractYoutubeId` regex, then keeps only a real YouTube id (exactly 11 of `A-Za-z0-9_-`). Security audit 04/11 (A-02): the
 * id is written into the embed page's HTML, and `[^&?/]+` also matches `"`, so a posted link like `youtu.be/x"onload="…` could add attributes
 * to the page every viewer loads. A link that is not a plain id plays nothing.
 */
internal fun extractYoutubeId(url: String): String? =
    Regex("(?:youtube\\.com/watch\\?v=|youtu\\.be/)([^&?/]+)").find(url)?.groupValues?.getOrNull(1)
        ?.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }
