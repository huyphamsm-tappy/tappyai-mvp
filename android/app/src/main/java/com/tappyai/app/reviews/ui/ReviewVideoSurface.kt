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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import com.tappyai.app.reviews.video.ClipStatus
import com.tappyai.app.reviews.video.clipStatusFor
import com.tappyai.app.reviews.video.clipStatusOffersRetry
import com.tappyai.app.reviews.video.shouldReaskAfterPlayerError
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
    playback: ClipPlayback? = null,
    /** The viewer's volume level (0..1) the player plays at while the sound is on (see [ClipVolume]). */
    volume: Float = 1f,
) {
    when (sourceType) {
        ReviewSourceType.YouTube -> ReviewYouTubeSurface(mediaUrl, thumbnail, active, audioUnlocked, paused, volume, playback, modifier)
        ReviewSourceType.TikTok, ReviewSourceType.Facebook ->
            ReviewExternalClipPreview(thumbnail, sourceUrl, modifier)
        // Explore video (server-side transcode): an `.m3u8` manifest plays through the HLS path; every older MP4 clip is untouched.
        else -> if (isHlsUrl(mediaUrl)) {
            ReviewHlsVideoSurface(mediaUrl, thumbnail, active, audioUnlocked, paused, onDuration, modifier, playback, volume)
        } else {
            ReviewUploadVideoSurface(mediaUrl, thumbnail, active, audioUnlocked, paused, onDuration, modifier, playback, volume)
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
    playback: ClipPlayback? = null,
    volume: Float = 1f,
) {
    val context = LocalContext.current
    val assetId = remember(url) { videoAssetIdFromManifestUrl(url) }
    val remote = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, ExploreVideoEntryPoint::class.java).remote()
    }
    var access by remember(url) { mutableStateOf<PlaybackAccess>(PlaybackAccess.Loading) }
    val httpFactory = remember(url) { DefaultHttpDataSource.Factory() }
    // Bumped to ask the server again (a fatal player error, or the viewer's "Try again"); `recoveries` counts the automatic re-asks.
    var attempt by remember(url) { mutableIntStateOf(0) }
    var recoveries by remember(url) { mutableIntStateOf(0) }

    // Ask while this page is the active one; renew at 80 % of the TTL. Leaving the page cancels the loop.
    LaunchedEffect(assetId, active, attempt) {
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
        ClipStatusBox(
            status = clipStatusFor(access),
            thumbnail = thumbnail,
            onRetry = { recoveries = 0; access = PlaybackAccess.Loading; attempt++ },
            modifier = modifier,
        )
        return
    }
    val manifestUrl = granted.grant.manifestUrl
    if (com.tappyai.core.common.SafeUrl.safeHttpsUrl(manifestUrl) == null) { // the server's grant is held to the same gate
        ClipStatusBox(ClipStatus.Failed, thumbnail, onRetry = { recoveries = 0; access = PlaybackAccess.Loading; attempt++ }, modifier = modifier)
        return
    }
    val player = remember(manifestUrl, attempt) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            this.volume = clipPlayerVolume(audioUnlocked, volume)
            setMediaSource(HlsMediaSource.Factory(httpFactory).createMediaSource(MediaItem.fromUri(manifestUrl)))
            prepare()
        }
    }
    ReviewExoSurface(
        player, thumbnail, active, audioUnlocked, paused, onDuration, granted.grant.overlay,
        playback = playback,
        volume = volume,
        onFatalError = {
            // A fatal source error is most often a lapsed or revoked cookie (403): drop the player, ask again, and only after
            // three tries show the error with "Try again" (web parity, useVideoPlayback).
            if (shouldReaskAfterPlayerError(recoveries)) {
                recoveries++
                access = PlaybackAccess.Loading
                attempt++
            } else {
                access = PlaybackAccess.Failed
            }
        },
        modifier = modifier,
    )
}

/**
 * What stands in for a clip that is not playing: the cover image (when the post has one) on a dark ground, a spinner while the
 * server is being asked, or a short sentence — with "Try again" when the failure may be temporary. Never a bare black frame.
 */
@Composable
private fun ClipStatusBox(
    status: ClipStatus,
    thumbnail: String?,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        if (thumbnail != null) TappyImage(url = thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        when (status) {
            ClipStatus.Loading -> CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
            ClipStatus.Unavailable, ClipStatus.Failed -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                // Clear of the feed's action rail on the right.
                modifier = Modifier.padding(start = 24.dp, end = 104.dp)
                    .background(Color(0x99000000), RoundedCornerShape(16.dp)).padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Text(
                    stringResource(
                        if (status == ClipStatus.Unavailable) R.string.explore_video_playback_unavailable else R.string.explore_video_playback_failed,
                    ),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                if (onRetry != null && clipStatusOffersRetry(status)) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x33FFFFFF))
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                    ) {
                        Text(stringResource(R.string.explore_video_playback_retry), color = Color.White)
                    }
                }
            }
        }
    }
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
    playback: ClipPlayback? = null,
    volume: Float = 1f,
) {
    val context = LocalContext.current
    var attempt by remember(url) { mutableIntStateOf(0) }
    var failed by remember(url) { mutableStateOf(false) }
    // Security review 02/12: a clip address is another user's data — played only when it is https + a public host (never file:/content:/LAN).
    if (failed || com.tappyai.core.common.SafeUrl.safeHttpsUrl(url) == null) {
        ClipStatusBox(ClipStatus.Failed, thumbnail, onRetry = { failed = false; attempt++ }, modifier = modifier)
        return
    }
    val player = remember(url, attempt) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            this.volume = clipPlayerVolume(audioUnlocked, volume)
            setMediaItem(MediaItem.fromUri(url))
            prepare()
        }
    }
    ReviewExoSurface(player, thumbnail, active, audioUnlocked, paused, onDuration, null, onFatalError = { failed = true }, modifier = modifier, playback = playback, volume = volume)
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
    onFatalError: () -> Unit,
    modifier: Modifier = Modifier,
    playback: ClipPlayback? = null,
    volume: Float = 1f,
) {
    val url = player
    val latestOnFatalError by rememberUpdatedState(onFatalError)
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
    // The feed's own TextureView, so the full-screen view can hand the player back to it.
    var feedView by remember(url) { mutableStateOf<TextureView?>(null) }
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

            // A source/decoder error used to leave the surface black forever; hand it to the caller, which re-asks or shows "Try again".
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                latestOnFatalError()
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
    LaunchedEffect(active, audioUnlocked, paused, volume) {
        player.volume = clipPlayerVolume(audioUnlocked, volume)
        if (active && !paused) player.play() else player.pause()
    }
    // Full screen: the same player, shown on a second view with the picture fitted; closing hands it back to the feed's view.
    if (playback != null && playback.fullscreen) {
        ClipFullscreenDialog(
            player = player,
            videoSize = videoSize,
            onClose = { playback.fullscreen = false },
            restoreFeedView = { feedView?.let { v -> runCatching { player.setVideoTextureView(v) } } },
        )
    }
    // The scrubber pill reads this player's clock and seeks it; the handle is cleared when the player is released.
    if (playback != null) {
        DisposableEffect(player) {
            playback.player = player
            onDispose {
                if (playback.player === player) playback.player = null
                playback.durationMs = 0L
                playback.fullscreen = false
            }
        }
        LaunchedEffect(player, active) {
            while (active) {
                val d = player.duration
                if (d > 0L) playback.durationMs = d
                playback.positionMs = player.currentPosition.coerceAtLeast(0L)
                delay(250)
            }
        }
    }
    // A square or landscape clip (a TikTok / Facebook re-upload) is shown whole over a blurred, enlarged cover instead of being cropped;
    // a phone-shaped clip keeps filling the page. Same rule as the web and iOS: width / height above 0.62 is fitted.
    val fit = videoSize?.let { shouldFitClip(it.width * (it.pixelWidthHeightRatio.takeIf { r -> r > 0f } ?: 1f), it.height.toFloat()) } == true
    val fitNow by rememberUpdatedState(fit)
    LaunchedEffect(fit, playback) { playback?.fitted = fit }
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (fit) {
            if (thumbnail != null && android.os.Build.VERSION.SDK_INT >= 31) {
                TappyImage(
                    url = thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.25f; scaleY = 1.25f }.blur(30.dp),
                )
            }
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (android.os.Build.VERSION.SDK_INT >= 31) 0.35f else 0.85f)))
        }
        // Poster first, player on top. Drawn UNDER rather than instead of, so there is no swap and
        // therefore no flash between the two.
        if (!firstFrameRendered && thumbnail != null && !fit) {
            TappyImage(
                url = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Buffering/first-frame wait: a spinner over the poster (or the dark ground) so the wait never reads as a dead black clip.
        if (!firstFrameRendered && active) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier.size(36.dp).align(Alignment.Center),
            )
        }
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { view ->
                    player.setVideoTextureView(view)
                    feedView = view
                    // Re-crop whenever the view's own bounds change (page size, insets).
                    view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> (v as TextureView).applyVideoTransform(videoSize, crop = !fitNow) }
                }
            },
            update = { view -> view.applyVideoTransform(videoSize, crop = !fit) },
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
            OverlayCanvas(overlay, positionMs, (vs.width * pixelAspect).toInt(), vs.height, crop = !fit, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * Centre-crop the decoder output inside this view. MediaCodec fills a TextureView's surface
 * regardless of aspect, so a 9:16 clip in a taller page was stretched; scaling the short axis up
 * by the aspect mismatch (about the centre) restores the picture and crops the overflow — what
 * `PlayerView`'s `RESIZE_MODE_ZOOM` does, without adding the media3-ui dependency here.
 */
/** The feed's picture (`crop = true`: fills the page, trims the overflow), a fitted clip (`crop = false`) or the whole picture inside the view with bars (full screen, `crop = false`); see [videoFitScale]. */
internal fun TextureView.applyVideoTransform(video: VideoSize?, crop: Boolean) {
    val vw = video?.width ?: return
    val vh = video.height
    if (vw <= 0 || vh <= 0 || width <= 0 || height <= 0) return
    val pixelAspect = video.pixelWidthHeightRatio.takeIf { it > 0f } ?: 1f
    val videoAspect = vw * pixelAspect / vh.toFloat()
    val viewAspect = width / height.toFloat()
    val (sx, sy) = videoFitScale(videoAspect, viewAspect, crop)
    val matrix = Matrix()
    matrix.setScale(sx, sy, width / 2f, height / 2f)
    setTransform(matrix)
}

/** YouTube embed — a muted, looping, controls-less autoplay iframe in a WebView, mounted only while
 *  [active] (off-screen shows the thumbnail), matching the web's in-view-only iframe. */
@Composable
private fun ReviewYouTubeSurface(
    mediaUrl: String,
    thumbnail: String?,
    active: Boolean,
    audioUnlocked: Boolean,
    paused: Boolean,
    volume: Float,
    playback: ClipPlayback?,
    modifier: Modifier = Modifier,
) {
    val videoId = remember(mediaUrl) { extractYoutubeId(mediaUrl) }
    // YouTube said "cannot play here" (embedding switched off, removed, private, or the player refused the page): the player is dropped
    // and the cover stays with a play control that opens the video on YouTube, instead of YouTube's own grey error box.
    var cannotPlay by remember(mediaUrl) { mutableStateOf(false) }
    LaunchedEffect(cannotPlay) { playback?.youtubeFailed = cannotPlay }
    // A YouTube clip fills the page itself: no dark foot under it (until it turns out it cannot play).
    LaunchedEffect(cannotPlay, playback) { playback?.fitted = !cannotPlay }
    var webView by remember(mediaUrl) { mutableStateOf<WebView?>(null) }
    var playerReady by remember(mediaUrl) { mutableStateOf(false) }
    // The card's play / pause, speaker and volume drive the page's player; the page reports its clock back for the scrubber.
    LaunchedEffect(webView, playerReady, paused, audioUnlocked, volume) {
        if (!playerReady) return@LaunchedEffect
        val w = webView ?: return@LaunchedEffect
        w.evaluateJavascript("cmd('${if (paused) "pauseVideo" else "playVideo"}')", null)
        w.evaluateJavascript(if (audioUnlocked) "cmd('unMute');cmd('setVolume',[${(volume.coerceIn(0f, 1f) * 100).toInt()}])" else "cmd('mute')", null)
    }
    DisposableEffect(webView, playback) {
        val w = webView
        playback?.onSeek = { ms -> w?.evaluateJavascript("cmd('seekTo',[${ms / 1000.0},true])", null) }
        onDispose {
            playback?.onSeek = null
            playback?.durationMs = 0L
        }
    }
    // The app leaves the screen (home button, lock): the page stops, so its sound never carries over to another clip.
    androidx.lifecycle.compose.LifecycleResumeEffect(webView) {
        webView?.onResume()
        onPauseOrDispose { webView?.onPause() }
    }
    Box(modifier = modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        // The cover is always underneath, so a player that cannot start never leaves a black screen.
        if (thumbnail != null) {
            TappyImage(
                url = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // When the player cannot play, only the cover stays: the card's always-visible "Xem trên YouTube" pill (above the tap layer,
        // verified on a Samsung A12 16/12) is the one way to open the video. A second play circle here sat under the tap layer and did nothing.
        if (!cannotPlay && active && videoId != null) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewClient = WebViewClient()
                        @Suppress("SetJavaScriptEnabled")
                        settings.javaScriptEnabled = true
                        addJavascriptInterface(YoutubeErrorBridge({ cannotPlay = true }, { posMs, durMs ->
                            playback?.positionMs = posMs
                            if (durMs > 0L) playback?.durationMs = durMs
                        }, { playerReady = true }), "YtBridge")
                        settings.mediaPlaybackRequiresUserGesture = false
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        // A page loaded with no address of its own reaches YouTube with no origin, and YouTube refuses to play it
                        // (a frozen picture, no message). The page's own address is tappyai.com, the same as the web and iOS: with a
                        // youtube.com base address and no `origin`, the player reached "ready" and then never started (iOS 1.1.7).
                        loadDataWithBaseURL("https://www.tappyai.com", youtubeEmbedHtml(videoId), "text/html", "utf-8", null)
                        playerReady = false
                        webView = this
                    }
                },
                onRelease = { webView = null; playerReady = false },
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
                        com.tappyai.app.openSafeWebUrl(context, sourceUrl) // UGC address: gated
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

/** IFrame API error codes that mean "this video will not play here": 2 bad id, 5 HTML5 error, 100 removed/private,
 *  101 / 150 embedding not allowed, 153 player configuration (missing referrer). */
internal fun isYoutubePlaybackError(code: String): Boolean = code in setOf("2", "5", "100", "101", "150", "152", "153", "timeout")

/** Receives the player's error code from the embed page's script and reports a playback error once, on the main thread. */
private class YoutubeErrorBridge(
    private val onCannotPlay: () -> Unit,
    private val onClock: (positionMs: Long, durationMs: Long) -> Unit,
    private val onPlayerReady: () -> Unit,
) {
    private var reported = false

    /** The player is ready for commands (sound, pause): until then they would be lost. */
    @android.webkit.JavascriptInterface
    fun onReady() {
        android.os.Handler(android.os.Looper.getMainLooper()).post(onPlayerReady)
    }

    /** The player's clock in seconds, for the scrubber; runs on a WebView thread, so it is handed to the main thread. */
    @android.webkit.JavascriptInterface
    fun onTime(positionSeconds: Double, durationSeconds: Double) {
        if (!positionSeconds.isFinite() || !durationSeconds.isFinite()) return
        val pos = (positionSeconds * 1000).toLong().coerceAtLeast(0L)
        val dur = (durationSeconds * 1000).toLong().coerceAtLeast(0L)
        android.os.Handler(android.os.Looper.getMainLooper()).post { onClock(pos, dur) }
    }

    @android.webkit.JavascriptInterface
    fun onError(code: String) {
        if (reported || !isYoutubePlaybackError(code)) return
        reported = true
        android.os.Handler(android.os.Looper.getMainLooper()).post(onCannotPlay)
    }
}

private fun youtubeEmbedHtml(videoId: String): String =
    // A Short is 9:16 and YouTube letterboxes it inside whatever frame it gets: the frame is at least as wide as 9:16 at the page's height,
    // so a Short fills the page (overflow at the sides is cut) instead of leaving black bars above and below.
    "<html><body style=\"margin:0;background:#000;overflow:hidden\">" +
        "<iframe id=\"yt\" style=\"position:absolute;top:0;left:0;width:100%;height:100%\" frameborder=\"0\" allow=\"autoplay; encrypted-media\" " +
        "src=\"https://www.youtube.com/embed/$videoId?enablejsapi=1&origin=https%3A%2F%2Fwww.tappyai.com&autoplay=1&mute=1&playsinline=1&loop=1&playlist=$videoId&controls=0&modestbranding=1&rel=0\">" +
        "</iframe>" +
        // The IFrame API reports "cannot play here" as an onError message; ask the player to send its events, relay the error code.
        "<script>" +
        "var alive=false,lastDur=0;" +
        "function cmd(fn,args){try{document.getElementById('yt').contentWindow.postMessage(JSON.stringify({event:'command',func:fn,args:args||[]}),'*');}catch(_){}}" +
        "window.addEventListener('message',function(e){try{var d=typeof e.data==='string'?JSON.parse(e.data):e.data;if(!d)return;" +
        "if(d.event==='infoDelivery'&&d.info){if(d.info.duration)lastDur=d.info.duration;if(d.info.currentTime!==undefined)YtBridge.onTime(d.info.currentTime,lastDur||0);}" +
        "if(d.event==='onReady'){YtBridge.onReady();}" +
        "if(d.event==='onError'){YtBridge.onError(String(d.info));}" +
        "if(d.event==='onStateChange'&&d.info===1)alive=true;" +
        "if(d.event==='infoDelivery'&&d.info&&d.info.playerState===1)alive=true;}catch(_){}});" +
        // YouTube's own error box (e.g. «152 - 4») is drawn inside the frame and is not always reported as a code: a video that never starts is "cannot play here".
        "setTimeout(function(){if(!alive){YtBridge.onError('timeout');}},12000);" +
        "var f=document.getElementById('yt');" +
        // The frame is sized from the window's real pixels, not from % / vh: in a WebView whose size is not known when the page loads those
        // are 0, and the player was a zero-height frame (sound, no picture). A Short is 9:16: the frame is at least that wide, so it fills the page.
        "function fit(){var w=window.innerWidth,h=window.innerHeight;if(!w||!h)return;var fw=Math.max(w,h*0.5625);f.style.width=fw+'px';f.style.height=h+'px';f.style.left=((w-fw)/2)+'px';}" +
        "fit();window.addEventListener('resize',fit);[100,400,1000,2500].forEach(function(ms){setTimeout(fit,ms);});" +
        "function listen(){try{f.contentWindow.postMessage(JSON.stringify({event:'listening',id:1,channel:'widget'}),'*');}catch(_){}}" +
        "f.addEventListener('load',function(){listen();setTimeout(listen,800);});" +
        // Autoplay sometimes stays at "ready" without starting: ask the player to play (muted) a few times before the 12 s give-up.
        "[1500,3500,6000].forEach(function(ms){setTimeout(function(){if(!alive)cmd('playVideo');},ms);});" +
        "</script></body></html>"

/**
 * Mirrors the web's `extractYoutubeId` regex, then keeps only a real YouTube id (exactly 11 of `A-Za-z0-9_-`). Security audit 04/11 (A-02): the
 * id is written into the embed page's HTML, and `[^&?/]+` also matches `"`, so a posted link like `youtu.be/x"onload="…` could add attributes
 * to the page every viewer loads. A link that is not a plain id plays nothing.
 */
internal fun extractYoutubeId(url: String, depth: Int = 0): String? {
    // Read the address as an address (host, path, `v` parameter) so every way a person copies a YouTube link gives its id: `v=` anywhere
    // in the query, m./music. hosts, youtube-nocookie, /shorts/ /embed/ /live/ /v/ /e/, an upper-case host, a missing https://, spaces,
    // and the attribution_link wrapper. Same rules as the web's `extractYouTubeId`.
    val raw = url.trim()
    if (raw.isEmpty() || depth > 2) return null
    val uri = runCatching { java.net.URI(if (Regex("^[A-Za-z][A-Za-z0-9+.-]*://").containsMatchIn(raw)) raw else "https://$raw") }.getOrNull() ?: return null
    var host = uri.host?.lowercase() ?: return null
    for (p in listOf("www.", "m.", "music.", "gaming.")) if (host.startsWith(p)) { host = host.removePrefix(p); break }
    val seg = (uri.rawPath ?: "").split('/').filter { it.isNotEmpty() }
    val query = (uri.rawQuery ?: "").split('&').filter { it.isNotEmpty() }.associate { kv ->
        kv.substringBefore('=') to runCatching { java.net.URLDecoder.decode(kv.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
    }
    val id: String? = when {
        host == "youtu.be" -> seg.firstOrNull()
        host == "youtube.com" || host == "youtube-nocookie.com" -> when {
            seg.firstOrNull() == "watch" -> query["v"]
            seg.firstOrNull() in setOf("shorts", "embed", "live", "v", "e") -> seg.getOrNull(1)
            seg.firstOrNull() == "attribution_link" ->
                return query["u"]?.let { inner -> extractYoutubeId("https://www.youtube.com" + (if (inner.startsWith("/")) "" else "/") + inner, depth + 1) }
            else -> null
        }
        else -> null
    }
    return id?.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }
}
