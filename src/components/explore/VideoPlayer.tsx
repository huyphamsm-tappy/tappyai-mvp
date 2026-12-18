'use client'
import { forwardRef, useCallback, useEffect, useImperativeHandle, useRef, useState } from 'react'
import { Play, Volume2, VolumeX } from 'lucide-react'
import { extractYouTubeId, placeholderFor } from '@/lib/links/platforms'
import { FIT_ASPECT_THRESHOLD, shouldFitClip, youTubeAspect } from '@/lib/explore/clipFit'
import { DefaultPlaybackSession } from '@/lib/playback/PlaybackSession'
import { createController } from '@/lib/playback/createController'
import type { LegacyUploadHandle } from '@/lib/playback/UploadCompatAdapter'
import type { PlaybackSession } from '@/lib/playback/types'
import { useVideoPlayback } from './useVideoPlayback'
import { OverlayOverVideo } from '@/components/video/overlay/OverlayOverVideo'
import { useTranslation } from '@/lib/i18n/useTranslation'

interface VideoPlayerProps {
  url: string
  thumbnail?: string
  sourceType?: string
  sourceUrl?: string
  // Whether this clip is the one currently in view. Playback is driven by this
  // flag (set by the feed from its exact scroll position) — NOT by a per-video
  // IntersectionObserver, which raced with the feed's own active-slide tracking
  // and left some clips stuck paused after scrolling back and forth.
  active?: boolean
  onWatchProgress?: (seconds: number, completionRate: number) => void
  onDurationKnown?: (d: number) => void
  // TikTok "use this sound": when set, the clip's OWN audio is replaced by this
  // track. The <video> stays muted and a single companion Audio — owned only
  // while this clip is active — plays in its place, mirrored to the video's
  // play/pause/loop. Falls back to the clip's own audio if the track fails to
  // load, so the clip is never silent. Only 'attached' clips pass this; an
  // 'original' clip already IS its own audio and passes nothing.
  soundUrl?: string
  soundVolume?: number
  // True as soon as the review row says the clip borrows a sound (origin ===
  // 'attached'), i.e. BEFORE soundUrl has resolved from the track fetch. The
  // mute decision must key off this, not soundUrl: in the feed the tap that
  // opens a clip unlocks audio first, so deciding by soundUrl let the video
  // start UNMUTED during the fetch gap and it was never re-muted → the clip's
  // own audio played over the borrowed track (the UAT failure). The parent
  // drops this back to false if the track fetch fails, which is the never-
  // silent fallback trigger.
  hasSound?: boolean
}

/**
 * What the feed gets back from a player: a PlaybackSession, nothing else.
 *
 * The feed expresses intent (`onUserPauseToggle`, `setActive`, visibility) and
 * never touches a controller, an element or the provider — that is the whole
 * point of the abstraction (architecture v3 §1/§2).
 */
export type VideoPlayerHandle = PlaybackSession

/* ── Global feed audio (TikTok/Reels model) ───────────────────────────────
   Every clip autoplays MUTED — the only mode browsers allow without a gesture.
   Sound "unlocks" on the user's first tap: we unmute + play() the active video
   inside the click handler's call stack. iOS Safari specifically requires play()
   to originate from a click (not touchstart/pointerdown) to allow unmuted
   playback — the old code listened to touchstart which fired first, set the
   flag, and then the click handler early-returned, so the unmute NEVER happened
   on iOS. Now only click triggers the notify, and every click re-notifies (no
   early return) so subsequent taps keep retrying if the first attempt fails.
   After the first successful unmuted play the page gains "audio permission" and
   subsequent clips play with sound automatically. Since 26/11/2026 the viewer can
   turn the sound off, per clip, with the speaker button (see clipMuted in the player). */
let feedAudioUnlocked = false

/**
 * Whether the page has already been granted audio by a user gesture.
 *
 * The feed reads this to keep its single-tap pause off the ONE tap that does the unlocking.
 * Measured on production 432cc7e: that tap started the sound and the pause timer then aborted it
 * 330ms later (`play REJECTED AbortError`), which is why sound only appeared on the second tap.
 */
export function isFeedAudioUnlocked(): boolean { return feedAudioUnlocked }

/**
 * True only inside the click that UNLOCKED the page's audio (the first click of the session). A stage that pauses on a tap must skip
 * that one tap: the unlock has just unmuted and played the clip, and a pause in the same click silenced it again — which is why sound
 * only arrived on the SECOND tap (owner, 21/11/2026, Khám phá stage). Read it with `consumeAudioUnlockTap()`.
 */
let unlockTapPending = false
export function consumeAudioUnlockTap(): boolean {
  const was = unlockTapPending
  unlockTapPending = false
  return was
}

/** IFrame API error codes that mean "this video will not play in an embed": bad id, HTML5 error, removed/private,
 *  embedding not allowed (101/150), player configuration (153). */
const YT_PLAYBACK_ERRORS = new Set(['2', '5', '100', '101', '150', '152', '153'])
/** A YouTube frame that has not reported "playing" after this long is treated as unable to play here. */
const YT_START_TIMEOUT_MS = 12000
const audioSubs = new Set<() => void>()
function notifyAudio() { audioSubs.forEach(fn => { try { fn() } catch {} }) }

/* ── Viewer's own mute choice, PER CLIP (owner 26/11/2026: "watch without sound", one clip at a time) ─────
   Separate from the browser's autoplay unlock above. Each player keeps its own `clipMuted` (below): while it is true THAT clip makes no
   sound (its own audio, an attached sound's companion track, a YouTube embed), whatever the unlock state. Other clips keep their sound. */
const mutedClips = new Set<string>()
if (typeof window !== 'undefined') {
  window.addEventListener('click', () => {
    unlockTapPending = !feedAudioUnlocked
    feedAudioUnlocked = true
    notifyAudio()
    // The click's own handlers run synchronously after this capture listener; whatever they did not consume is dropped.
    if (unlockTapPending) setTimeout(() => { unlockTapPending = false }, 0)
  }, { capture: true, passive: true } as AddEventListenerOptions)
}

const VideoPlayer = forwardRef<VideoPlayerHandle, VideoPlayerProps>(function VideoPlayer(
  { url, thumbnail, sourceType = 'upload', sourceUrl, active = false, onWatchProgress, onDurationKnown, soundUrl, soundVolume = 1, hasSound = false },
  ref
) {
  const { t } = useTranslation()
  const videoRef = useRef<HTMLVideoElement>(null)
  // Explore video pipeline: a post whose media_url is an HLS manifest is played through the playback endpoint + signed CDN cookie (native HLS on Safari/iOS, hls.js elsewhere).
  // For every other URL (old MP4 posts, YouTube) this hook does nothing at all and the <video> below keeps `src={url}` exactly as before.
  const hlsPlayback = useVideoPlayback({ url, videoRef })
  // This clip's own mute (the speaker button). A ref too, because the audio effects below read it without re-running.
  // Remembered per clip for the whole visit (module-level set keyed by the clip's url): the player is unmounted when the viewer swipes away, and coming back must keep it muted.
  const [clipMuted, setClipMuted] = useState(() => mutedClips.has(url))
  const clipMutedRef = useRef(clipMuted)
  // The browser keeps every clip silent until the first tap on the page (autoplay rule). Until then the button must SAY it is silent, and its tap turns the sound on.
  const [audioUnlocked, setAudioUnlocked] = useState(feedAudioUnlocked)
  useEffect(() => {
    const sync = () => setAudioUnlocked(feedAudioUnlocked)
    audioSubs.add(sync)
    sync()
    return () => { audioSubs.delete(sync) }
  }, [])
  const shownMuted = clipMuted || !audioUnlocked
  const toggleClipMuted = () => {
    // What the button showed when it was tapped decides: silent -> sound on, sound -> silent.
    const next = !shownMuted
    clipMutedRef.current = next
    if (next) mutedClips.add(url); else mutedClips.delete(url)
    setClipMuted(next)
    notifyAudio() // every clip's audio hooks re-read their own flag; only this one changed
  }
  const startRef = useRef<number | null>(null)
  const watchedRef = useRef(0)
  const [playing, setPlaying] = useState(false)
  // Set from the clip's real pixel size once known (see lib/explore/clipFit): true → shown whole over a blur instead of cropped to fill.
  const [fitVideo, setFitVideo] = useState(false)
  const [showPlayIcon, setShowPlayIcon] = useState(false)
  const userPausedRef = useRef(false) // true only while the user long-pressed to pause
  const activeRef = useRef(active)
  activeRef.current = active
  // Attached-sound state, read from the video effects without re-running them.
  // hasSound (not soundUrl) drives muting so the video is muted from the very
  // first frame, before the borrowed track's URL has resolved.
  const hasSoundRef = useRef(hasSound)
  hasSoundRef.current = hasSound
  const hadSoundRef = useRef(false) // for the one-shot fetch-failure fallback
  const companionRef = useRef<HTMLAudioElement | null>(null)
  const soundFailedRef = useRef(false)
  // Keep watch callback in a ref so the playback effect doesn't restart the
  // video when the parent passes a fresh function identity on re-render.
  const onWatchProgressRef = useRef(onWatchProgress)
  onWatchProgressRef.current = onWatchProgress
  const ytContainerRef = useRef<HTMLDivElement>(null)
  const [ytActive, setYtActive] = useState(false)
  const ytActiveRef = useRef(false)
  ytActiveRef.current = ytActive
  // YouTube iframe control via the official IFrame Player API over postMessage
  // (enablejsapi=1). No SDK script is loaded — CSP script-src doesn't allow one —
  // so we send commands directly to the frame's contentWindow. This is how the
  // feed's tap-to-unmute reaches the YouTube player (it can't touch a <video>).
  const ytFrameRef = useRef<HTMLIFrameElement>(null)
  const ytCmd = (func: string, args: unknown[] = []) => {
    try { ytFrameRef.current?.contentWindow?.postMessage(JSON.stringify({ event: 'command', func, args }), '*') } catch {}
  }

  // YouTube says "cannot play here" (embedding switched off by the owner, removed, private, or the player refused the page)
  // as an onError message from the IFrame API. Then the player is dropped and the card shows the cover with a
  // "watch on YouTube" link (the same branch old external rows use) instead of YouTube's own grey error box.
  const [ytFailed, setYtFailed] = useState(false)
  useEffect(() => {
    if (sourceType !== 'youtube') return
    // YouTube's own error box (e.g. "Mã lỗi: 152 - 4") is drawn inside the frame and is not always reported as a code, so a
    // frame that never reports "playing" within 12 s counts as "cannot play here" too.
    let alive = false
    const timer = ytActive ? window.setTimeout(() => { if (!alive) setYtFailed(true) }, YT_START_TIMEOUT_MS) : undefined
    const onMessage = (e: MessageEvent) => {
      if (e.source !== ytFrameRef.current?.contentWindow) return
      try {
        const d = typeof e.data === 'string' ? JSON.parse(e.data) : e.data
        if (d?.event === 'onError' && YT_PLAYBACK_ERRORS.has(String(d.info))) setYtFailed(true)
        if (d?.event === 'onStateChange' && d.info === 1) alive = true
        if (d?.event === 'infoDelivery' && d.info?.playerState === 1) alive = true
      } catch {}
    }
    window.addEventListener('message', onMessage)
    return () => { window.removeEventListener('message', onMessage); if (timer) window.clearTimeout(timer) }
  }, [sourceType, ytActive])

  // YouTube embeds only stream while in view — otherwise every mounted card
  // autoplayed its own iframe simultaneously (bandwidth/CPU/battery drain).
  useEffect(() => {
    if (sourceType !== 'youtube') return
    const el = ytContainerRef.current
    if (!el) return
    const observer = new IntersectionObserver(
      ([entry]) => setYtActive(entry.isIntersecting && entry.intersectionRatio >= 0.5),
      { threshold: 0.5 }
    )
    observer.observe(el)
    return () => observer.disconnect()
  }, [sourceType])

  // YouTube audio: the iframe autoplays MUTED (browser policy). When the feed's
  // audio session unlocks (first user click, shared with native clips), unmute
  // the active YouTube player via the IFrame API — mirroring how a native <video>
  // gains sound. Nothing to unmute until the frame exists (mounted when ytActive).
  useEffect(() => {
    if (sourceType !== 'youtube') return
    const applyAudio = () => {
      if (!ytActiveRef.current || !feedAudioUnlocked) return
      if (clipMutedRef.current) { ytCmd('mute'); return }
      ytCmd('unMute'); ytCmd('setVolume', [100])
    }
    audioSubs.add(applyAudio)
    return () => { audioSubs.delete(applyAudio) }
  }, [sourceType])

  // ── Playback, driven purely by `active` ──────────────────────────────────
  // Active → play (always starting muted, so it can NEVER be blocked), retrying
  // until the media is ready, then apply sound. Inactive → pause + bank watch
  // time. Deterministic: the feed says which slide is active; no observer race.
  useEffect(() => {
    const v = videoRef.current
    if (!v || sourceType !== 'upload') return

    if (!active) {
      // Inactive → pause and record how long it was watched.
      v.pause()
      if (startRef.current !== null) {
        watchedRef.current += (Date.now() - startRef.current) / 1000
        startRef.current = null
        if (onWatchProgressRef.current && v.duration > 0) {
          onWatchProgressRef.current(watchedRef.current, Math.min(watchedRef.current / v.duration, 1))
        }
      }
      return
    }

    // Active → a self-healing watchdog. Whatever pauses the clip (iOS blocking
    // an unmute, decode pressure, media not buffered yet, a stray policy pause),
    // this resumes it within 300ms — UNLESS the user long-pressed to pause. This
    // is what makes "some clips stay paused when scrolled to" impossible: the
    // clip cannot stay paused against the user's intent, no matter the cause.
    userPausedRef.current = false
    startRef.current = Date.now()
    let disposed = false

    const ensurePlaying = () => {
      if (disposed || userPausedRef.current || !activeRef.current) return
      // Attached-sound INVARIANT, enforced on every tick (not just at play
      // start): while the borrowed track is the intended audio source, the
      // <video> must be muted — even if it is already playing. This closes the
      // race where the video started unmuted before soundUrl resolved and the
      // old play-start-only decision could never re-mute it.
      if (hasSoundRef.current && !soundFailedRef.current && !v.muted) v.muted = true
      if (!v.paused) return
      // A clip with a (working) attached sound keeps its <video> muted — the
      // borrowed track carries the audio from the companion Audio. Otherwise:
      // if audio is unlocked (page gained permission from a prior click), try
      // playing unmuted, falling back to muted if the browser rejects.
      v.muted = hasSoundRef.current && !soundFailedRef.current ? true : (!feedAudioUnlocked || clipMutedRef.current)
      v.play().catch(() => {
        if (feedAudioUnlocked) {
          v.muted = true
          v.play().catch(() => {})
        }
      })
    }

    ensurePlaying()
    v.addEventListener('canplay', ensurePlaying)
    v.addEventListener('loadeddata', ensurePlaying)
    const watchdog = setInterval(ensurePlaying, 300)

    return () => {
      disposed = true
      clearInterval(watchdog)
      v.removeEventListener('canplay', ensurePlaying)
      v.removeEventListener('loadeddata', ensurePlaying)
    }
  }, [active, sourceType])

  // React to global audio unlock (click). This callback runs in the click
  // handler's synchronous call stack — the only path iOS Safari honors for
  // unmuting media. Every click re-fires (no early return) so a failed first
  // attempt (e.g. touchstart set the flag but click hadn't fired yet) retries.
  useEffect(() => {
    const onChange = () => {
      const v = videoRef.current
      if (!v || !activeRef.current) return
      // The viewer chose "no sound" for THIS clip: keep (or put) it on mute whatever the unlock state.
      if (clipMutedRef.current) { if (!v.muted) v.muted = true; return }
      if (!feedAudioUnlocked) return
      // Attached sound replaces the video's audio — keep the <video> muted; the
      // companion effect starts the borrowed track on this same unlock signal.
      if (hasSoundRef.current && !soundFailedRef.current) return
      if (!v.muted) return
      v.muted = false
      v.play().catch(() => {
        v.muted = true
        v.play().catch(() => {})
      })
    }
    audioSubs.add(onChange)
    return () => { audioSubs.delete(onChange) }
  }, [])

  // ── Attached sound (TikTok "use this sound") ─────────────────────────────
  // Only the ACTIVE clip owns an Audio instance — created here, destroyed on
  // deactivate/unmount — so there is never more than one and none leak. The
  // <video> is kept muted (see ensurePlaying) and this single track plays in its
  // place, mirrored to the video's play/pause/loop. If it can't load we flip
  // soundFailedRef and let the video's own audio through, so it's never silent.
  useEffect(() => {
    const v = videoRef.current
    if (!v || sourceType !== 'upload' || !soundUrl || !active) return
    soundFailedRef.current = false
    // The borrowed track owns the audio from this moment — mute the video NOW
    // (don't wait for the watchdog tick) in case it is already playing unmuted.
    v.muted = true
    const audio = new Audio()
    audio.loop = true
    audio.preload = 'auto'
    audio.volume = soundVolume
    audio.src = soundUrl
    companionRef.current = audio

    // If the companion joins while the video is already mid-play (soundUrl
    // resolved after playback started), align to the video's clock instead of
    // starting the track from 0 against a half-played clip.
    const alignToVideo = () => {
      if (isFinite(audio.duration) && audio.duration > 0 && v.currentTime > 0.3) {
        audio.currentTime = v.currentTime % audio.duration
      }
    }
    audio.addEventListener('loadedmetadata', alignToVideo)

    // Silent until the page's audio is unlocked (first tap) — matching a normal
    // clip's muted autoplay; then the sound plays whenever the video is playing.
    const syncPlay = () => {
      if (clipMutedRef.current) { audio.pause(); return }
      if (soundFailedRef.current || !feedAudioUnlocked || v.paused) return
      audio.play().catch(() => {})
    }
    const onPause = () => audio.pause()
    let lastT = 0
    const onTime = () => {
      if (v.currentTime + 0.25 < lastT) audio.currentTime = 0 // video looped → restart sound
      lastT = v.currentTime
      syncPlay() // self-heal if the browser paused the audio
    }
    const onFail = () => {
      soundFailedRef.current = true
      audio.pause()
      // Fall back to the clip's own audio so it is never silent.
      if (feedAudioUnlocked && !clipMutedRef.current && !userPausedRef.current) v.muted = false
    }
    v.addEventListener('play', syncPlay)
    v.addEventListener('pause', onPause)
    v.addEventListener('timeupdate', onTime)
    audio.addEventListener('error', onFail)
    audioSubs.add(syncPlay) // react to the global audio-unlock click
    syncPlay() // the video may already be rolling

    return () => {
      audioSubs.delete(syncPlay)
      v.removeEventListener('play', syncPlay)
      v.removeEventListener('pause', onPause)
      v.removeEventListener('timeupdate', onTime)
      audio.removeEventListener('error', onFail)
      audio.removeEventListener('loadedmetadata', alignToVideo)
      audio.pause()
      audio.src = ''
      companionRef.current = null
    }
  }, [active, soundUrl, soundVolume, sourceType])

  // Never-silent fallback: the parent drops hasSound back to false when the
  // borrowed track can't be fetched at all (useMusicTrack finished with no
  // track). One-shot unmute of the video's own audio — same try-unmuted /
  // fall-back-muted pattern as the unlock handler, so iOS can't fight it.
  useEffect(() => {
    if (hasSound) { hadSoundRef.current = true; return }
    if (!hadSoundRef.current) return
    hadSoundRef.current = false
    const v = videoRef.current
    if (v && activeRef.current && feedAudioUnlocked && !clipMutedRef.current && !userPausedRef.current) {
      v.muted = false
      v.play().catch(() => {
        v.muted = true
        v.play().catch(() => {})
      })
    }
  }, [hasSound])

  // Manual pause/resume, driven by the feed's long-press gesture. While the
  // user has paused, the play icon stays up as a cue; resuming hides it.
  const togglePlay = () => {
    const v = videoRef.current
    if (!v || sourceType !== 'upload') return
    if (v.paused) {
      userPausedRef.current = false
      v.play().catch(() => {})
      setShowPlayIcon(false)
    } else {
      userPausedRef.current = true
      v.pause()
      setShowPlayIcon(true)
    }
  }
  // ── Unified playback (WEB-EXPLORE-YOUTUBE-001, Phase 1) ──────────────────
  // The clip's PlaybackSession is created once per mount and exposed to the feed
  // as the ONLY playback surface: the feed never sees a controller or an element.
  // Nothing above this line changed — for uploads the session delegates back into
  // the existing implementation (ownsLifecycle), so upload behaviour is untouched.
  const legacyHandleRef = useRef<LegacyUploadHandle | null>(null)
  legacyHandleRef.current = { togglePlay, getVideo: () => videoRef.current }

  const sessionRef = useRef<DefaultPlaybackSession | null>(null)

  /**
   * 🚨 THE SESSION IS FETCHED THROUGH HERE, NEVER READ OFF THE REF DIRECTLY.
   *
   * React 18 StrictMode mounts, unmounts and remounts every component in dev.
   * The unmount runs the cleanup below, which calls `dispose()`; the remount
   * re-runs the effects but does NOT re-run the render body, so a session
   * created there stayed in the ref — disposed — for the rest of the page's
   * life. `DefaultPlaybackSession` ignores every input once disposed, so
   * `onUserPauseToggle()` became a silent no-op and NO CLIP COULD BE PAUSED IN
   * DEV, on the feed as well as on Explore. Production was unaffected, which is
   * exactly why it survived: the bug was invisible in the build that ships and
   * present in the one people develop against.
   *
   * Recreating on demand fixes it at the lifecycle rather than around it:
   * dispose still tears the old session down, and the next caller — the effect
   * below, or the feed through the handle — gets a live one. StrictMode is not
   * disabled, autoplay is not touched, and a real unmount still disposes.
   */
  const getSession = useCallback((): DefaultPlaybackSession => {
    if (sessionRef.current === null || sessionRef.current.isDisposed()) {
      sessionRef.current = new DefaultPlaybackSession(
        url,
        createController({
          sourceType,
          getFrame: () => ytFrameRef.current,
          getLegacyUploadHandle: () => legacyHandleRef.current,
        }),
      )
    }
    return sessionRef.current
  }, [url, sourceType])

  // `active` is the single playback authority (architecture v3 §3).
  useEffect(() => { getSession().setActive(active) }, [active, getSession])
  useEffect(() => () => { sessionRef.current?.dispose() }, [])

  /**
   * 🔑 A STABLE FACADE, not the instance.
   *
   * `useImperativeHandle(ref, () => sessionRef.current!, [])` handed the feed
   * the object that existed at mount — the very one StrictMode was about to
   * dispose. Every method here resolves the CURRENT session at call time, so
   * the feed's handle can never go stale, and the sticky user-pause intent still
   * lives in the session rather than in this component.
   */
  useImperativeHandle(ref, (): PlaybackSession => ({
    get slideId() { return getSession().slideId },
    getPlaybackState: () => getSession().getPlaybackState(),
    isUserPaused: () => getSession().isUserPaused(),
    isAutoplayEligible: () => getSession().isAutoplayEligible(),
    isAudioUnlocked: () => getSession().isAudioUnlocked(),
    isDocumentVisible: () => getSession().isDocumentVisible(),
    isDisposed: () => sessionRef.current?.isDisposed() ?? true,
    setActive: (a: boolean) => getSession().setActive(a),
    setInRenderWindow: (w: boolean) => getSession().setInRenderWindow(w),
    onUserPauseToggle: () => getSession().onUserPauseToggle(),
    onAudioUnlocked: () => getSession().onAudioUnlocked(),
    onVisibilityChange: (v: boolean) => getSession().onVisibilityChange(v),
    onPageHide: () => getSession().onPageHide(),
    dispose: () => sessionRef.current?.dispose(),
  }), [getSession])

  // If the browser paused the active clip without the user asking (most often
  // iOS rejecting an unmute), assume sound was the culprit and drop back to
  // muted so the watchdog's next tick can resume it and it stays playing.
  const handlePause = () => {
    setPlaying(false)
    const v = videoRef.current
    if (!v) return
    if (activeRef.current && !userPausedRef.current && !v.ended && !v.muted) {
      v.muted = true
    }
  }

  // YouTube: iframe embed, autoplay muted, tap-to-unmute via the IFrame API.
  if (sourceType === 'youtube' && !ytFailed) {
    const videoId = extractYouTubeId(url)
    const ytPoster = thumbnail || placeholderFor('youtube')
    if (!videoId) return <img src={ytPoster} alt="" className="absolute inset-0 w-full h-full object-cover" />
    // A normal (landscape) YouTube link is shown whole, centred over a blurred copy of its cover; a Shorts link fills the page.
    const ytAspect = youTubeAspect(url)
    const ytFit = ytAspect > FIT_ASPECT_THRESHOLD
    return (
      <div ref={ytContainerRef} className="absolute inset-0 bg-black overflow-hidden">
        {ytFit ? (
          <>
            <img src={ytPoster} alt="" aria-hidden className="absolute inset-0 w-full h-full object-cover blur-2xl scale-125 opacity-70" onError={e => { (e.currentTarget as HTMLImageElement).src = placeholderFor('youtube') }} />
            {!ytActive && <img src={ytPoster} alt="" className="absolute left-0 right-0 top-1/2 -translate-y-1/2 w-full object-contain" style={{ aspectRatio: ytAspect }} />}
          </>
        ) : (
          <img src={ytPoster} alt="" className={`absolute inset-0 w-full h-full object-cover ${ytActive ? 'opacity-30' : 'opacity-100'}`} onError={e => { (e.currentTarget as HTMLImageElement).src = placeholderFor('youtube') }} />
        )}
        {ytActive && (
          <iframe
            ref={ytFrameRef}
            src={`https://www.youtube.com/embed/${videoId}?enablejsapi=1&autoplay=1&mute=1&playsinline=1&loop=1&playlist=${videoId}&controls=0&modestbranding=1`}
            className={ytFit ? 'absolute left-0 right-0 top-1/2 -translate-y-1/2 w-full' : 'absolute inset-0 w-full h-full'}
            style={ytFit ? { aspectRatio: ytAspect } : undefined}
            allow="autoplay; encrypted-media"
            allowFullScreen
            title="video"
            onLoad={() => {
              // Ask the player to report its events (including onError) back to this page.
              const listen = () => { try { ytFrameRef.current?.contentWindow?.postMessage(JSON.stringify({ event: 'listening', id: 1, channel: 'widget' }), '*') } catch {} }
              listen(); setTimeout(listen, 800)
              if (feedAudioUnlocked && !clipMutedRef.current) { ytCmd('unMute'); ytCmd('setVolume', [100]) }
            }}
          />
        )}
        <div className="v3-vp-shade absolute inset-0 bg-gradient-to-t from-black/80 via-transparent to-black/20 pointer-events-none" />
        <MuteButton muted={shownMuted} onToggle={toggleClipMuted} />
      </div>
    )
  }

  // Unsupported / removed provider (legacy TikTok, pre-V1 Facebook/Instagram):
  // graceful poster + "watch externally" link. These are never created anymore —
  // this branch keeps old rows readable and never renders a broken player.
  if (sourceType !== 'upload') {
    const poster = thumbnail || placeholderFor(sourceType)
    return (
      <div className="absolute inset-0 bg-black flex items-center justify-center">
        <img src={poster} alt="" className="absolute inset-0 w-full h-full object-cover" onError={e => { (e.currentTarget as HTMLImageElement).src = placeholderFor(sourceType) }} />
        <div className="absolute inset-0 bg-black/50" />
        <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-transparent to-black/20 pointer-events-none" />
        {/* Only an https link is ever offered: rows stored before the server checked the link may hold another scheme (e.g. javascript:). */}
        {sourceUrl && /^https:\/\//i.test(sourceUrl) && (
          <a href={sourceUrl} target="_blank" rel="noopener noreferrer" className="relative z-10 flex flex-col items-center gap-2" onClick={e => e.stopPropagation()}>
            <div className="w-16 h-16 bg-white/20 rounded-full flex items-center justify-center backdrop-blur-sm">
              <Play size={28} className="text-white fill-white" />
            </div>
            <span className="text-white text-sm font-semibold bg-black/50 px-3 py-1 rounded-full backdrop-blur-sm">{t('video.player.watch')}</span>
          </a>
        )}
      </div>
    )
  }

  // Native upload video. No tap handler here — the feed's gesture layer owns
  // taps (double-tap = like); pause is via long-press → togglePlay().
  return (
    <div className="absolute inset-0 bg-black overflow-hidden">
      {/* A square / landscape / pre-framed clip is shown whole: the blurred cover fills what the picture leaves. */}
      {fitVideo && (
        <img src={thumbnail || placeholderFor('upload')} alt="" aria-hidden className="absolute inset-0 w-full h-full object-cover blur-2xl scale-125 opacity-70" />
      )}
      {!playing && (
        <img src={thumbnail || placeholderFor('upload')} alt="" className={`absolute inset-0 w-full h-full ${fitVideo ? 'object-contain' : 'object-cover'}`} onError={e => { (e.currentTarget as HTMLImageElement).src = placeholderFor('upload') }} />
      )}
      <video
        ref={videoRef}
        // HLS: the hook attaches the stream (native or hls.js) once the server has allowed it; setting the manifest URL here would hit the CDN without its cookie.
        src={hlsPlayback.isHls ? undefined : url}
        className={`absolute inset-0 w-full h-full ${fitVideo ? 'object-contain' : 'object-cover'}`}
        muted
        playsInline
        loop
        // preload="auto": the feed only mounts a <video> for the active slide and
        // its immediate neighbours, so at most a few buffer at once — safe for
        // iOS Safari's media-element cap — and neighbours warm up before the swipe.
        preload="auto"
        onPlay={() => setPlaying(true)}
        onPause={handlePause}
        onLoadedMetadata={e => {
          onDurationKnown?.(e.currentTarget.duration)
          setFitVideo(shouldFitClip(e.currentTarget.videoWidth, e.currentTarget.videoHeight))
        }}
        onError={() => { setPlaying(false) }}
      />
      {/* The post's text layers (Explore video): drawn from the JSON the playback answer carried; mounted only when there is any, so other posts pay nothing. */}
      {hlsPlayback.overlayDoc && <OverlayOverVideo doc={hlsPlayback.overlayDoc} videoRef={videoRef} />}
      <div className="v3-vp-shade absolute inset-0 bg-gradient-to-t from-black/80 via-transparent to-black/20 pointer-events-none" />
      {hlsPlayback.status === 'error' && (
        <div className="absolute inset-0 flex flex-col items-center justify-center gap-3 bg-black/60 px-6 text-center" data-testid="video-playback-error">
          <span className="text-white text-sm">
            {hlsPlayback.errorCode === 'unavailable' ? t('video.player.unavailable') : hlsPlayback.errorCode === 'unsupported' ? t('video.player.unsupported') : t('video.player.network')}
          </span>
          {hlsPlayback.errorCode !== 'unavailable' && hlsPlayback.errorCode !== 'unsupported' && (
            <button
              type="button"
              className="rounded-full bg-white/20 px-4 py-1.5 text-sm font-semibold text-white backdrop-blur-sm"
              onClick={e => { e.stopPropagation(); hlsPlayback.retry() }}
            >
              {t('video.player.retry')}
            </button>
          )}
        </div>
      )}
      {showPlayIcon && (
        <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
          <div className="w-16 h-16 bg-white/20 rounded-full flex items-center justify-center backdrop-blur-sm">
            <Play size={28} className="text-white fill-white" />
          </div>
        </div>
      )}
      <MuteButton muted={shownMuted} onToggle={toggleClipMuted} />
    </div>
  )
})

/** The speaker button of ONE clip. Its tap never reaches the feed's gestures (no pause, no like). */
function MuteButton({ muted, onToggle }: { muted: boolean; onToggle: () => void }) {
  const { t } = useTranslation()
  const label = t(muted ? 'video.player.soundOn' : 'video.player.soundOff')
  return (
    <button
      type="button"
      data-testid="video-mute-toggle"
      aria-label={label}
      aria-pressed={muted}
      title={label}
      onClick={e => { e.stopPropagation(); onToggle() }}
      onPointerDown={e => e.stopPropagation()}
      onTouchStart={e => e.stopPropagation()}
      className="absolute right-3 top-14 z-20 flex h-9 w-9 items-center justify-center rounded-full bg-black/45 text-white backdrop-blur-sm"
    >
      {muted ? <VolumeX size={18} /> : <Volume2 size={18} />}
    </button>
  )
}

export default VideoPlayer
