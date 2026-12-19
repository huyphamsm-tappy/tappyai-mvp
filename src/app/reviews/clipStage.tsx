'use client'

import { SHOW_ASK_ABOUT_CLIP } from '@/lib/config/product'
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import Link from 'next/link'
import Image from '@/components/media/SafeImage'
import {
  ChevronLeft, ChevronRight, Heart, MessageCircle, Share2, Bookmark, Repeat2,
  Loader2, AlertCircle, PlayCircle, Play, Pause, MapPin, MoreHorizontal, Maximize2, Trash2, EyeOff, Plus, Volume2, VolumeX,
} from 'lucide-react'
import VideoPlayer, { consumeAudioUnlockTap, type VideoPlayerHandle } from '@/components/explore/VideoPlayer'
import LinkPoster from '@/components/LinkPoster'
import { TappyMascot } from '@/components/TappyMascot'
import { useTranslation } from '@/lib/i18n/useTranslation'
import { isShareOnlyName, ago, type Review } from './feedShared'
import { useRepost } from '@/lib/share/useRepost'
import { track } from '@/lib/tracking/tracker'
import { askTappyPlaceEvent, type AskTappyPlaceSurface } from '@/lib/explore/clipVenueEvidence'
import { SafetyMenu } from '@/components/safety/SafetyMenu'

// ── THE shared clip stage (B3, 2026-10-02) ──────────────────────────────────
//
// The Khám phá (Explore) desktop stage — the 3D card strip, side cards, progress line, "Hỏi Tappy
// về video này", Post CTA, thumbnail navigator — extracted from ExploreStage so that the same
// presentation is the clip viewer of the whole app: Explore feeds it its feed; `SharedClipViewer`
// feeds it the clip(s) of a profile grid, a share link, a notification, Saved... Everything below is
// a move, not a rewrite. ExploreStage's contract notes (one <video>, one `active` index, real data
// only) apply unchanged.

const DRAWN = 3

/** What a card can ask Tappy about: the place when there is one, else the caption.
 *  It never invents a subject; with neither, there is no bridge. */
export function askSubject(r: Review): string | null {
  if (!isShareOnlyName(r.place_name)) return r.place_name
  const caption = (r.body ?? '').trim()
  return caption.length > 0 ? caption : null
}

/** 1234 → "1.2k". The feed's own number, shortened the way the reference shows it. */
export function shortCount(n: number | null | undefined): string {
  const v = Math.max(0, Math.floor(n ?? 0))
  if (v < 1000) return String(v)
  if (v < 10000) return `${(v / 1000).toFixed(1).replace(/\.0$/, '')}k`
  if (v < 1000000) return `${Math.round(v / 1000)}k`
  return `${(v / 1000000).toFixed(1).replace(/\.0$/, '')}M`
}

const mmss = (s: number) => {
  const t = Math.max(0, Math.floor(s))
  return `${String(Math.floor(t / 60)).padStart(2, '0')}:${String(t % 60).padStart(2, '0')}`
}

// ── The spatial model ───────────────────────────────────────────────────────
//
// Measured off the approved reference (1536 × 1024): the active card is 1.555 times
// as tall as it is wide (see `widthShare` for its width); the neighbours' centres
// sit ±0.82 card-widths from the middle, the far pair ±1.3, and each step back is
// smaller and turned further away. Each row is indexed by |distance|: 0 = active,
// 1 = neighbour, 2 = far, 3 = the slot a card leaves from / arrives at. A drag
// interpolates between the rows, so the space turns with the finger.
interface Geometry { x: number[]; z: number[]; rot: number[]; sc: number[]; op: number[]; widthShare: number; heightShare: number }
const GEOMETRY: Record<'desktop' | 'tablet', Geometry> = {
  // Measured off the approved reference's MAIN region (the stage between the sidebar and the
  // right column, ~1040px wide at 1536): the active card is ~0.4 of it; the neighbours' centres
  // sit ±0.77 card-widths out, turned ~32°, the far pair ±1.14, turned ~45°.
  desktop: { x: [0, 0.77, 1.14, 1.45], z: [0, -120, -260, -420], rot: [0, 32, 45, 50], sc: [1, 0.76, 0.6, 0.5], op: [1, 0.96, 0.86, 0], widthShare: 0.4, heightShare: 0.78 },
  tablet: { x: [0, 0.7, 1.12, 1.4], z: [0, -180, -360, -500], rot: [0, 24, 36, 42], sc: [1, 0.8, 0.62, 0.5], op: [1, 0.9, 0.7, 0], widthShare: 0.5, heightShare: 0.7 },
}

const lerp = (a: number, b: number, t: number) => a + (b - a) * t

/**
 * The transform for a card at continuous offset `o` (integer distance minus the
 * live drag progress). Symmetric: the sign only flips x and the turn.
 */
export function slotTransform(o: number, g: Geometry, cardW: number): { transform: string; opacity: number } {
  const sign = o < 0 ? -1 : 1
  const a = Math.min(Math.abs(o), DRAWN)
  const i = Math.min(Math.floor(a), DRAWN - 1)
  const t = a - i
  const x = lerp(g.x[i], g.x[i + 1], t) * cardW * sign
  const z = lerp(g.z[i], g.z[i + 1], t)
  const rot = lerp(g.rot[i], g.rot[i + 1], t) * -sign
  const sc = lerp(g.sc[i], g.sc[i + 1], t)
  const op = a >= DRAWN ? 0 : lerp(g.op[i], g.op[i + 1], t)
  return {
    transform: `translate3d(calc(-50% + ${x.toFixed(1)}px), -50%, ${z.toFixed(1)}px) rotateY(${rot.toFixed(2)}deg) scale(${sc.toFixed(3)})`,
    opacity: op,
  }
}

/** Which role a card plays, from its INTEGER distance — the drag never changes roles. */
export function slotRole(d: number): 'active' | 'near' | 'far' | 'hidden' {
  const a = Math.abs(d)
  return a === 0 ? 'active' : a === 1 ? 'near' : a === 2 ? 'far' : 'hidden'
}

export type Me = { id: string; avatarUrl: string | null } | null

/** The interactions every host shares (Explore's own, moved): optimistic like/save WITH rollback, follow, remove. */
export function useClipActions(
  setRows: React.Dispatch<React.SetStateAction<Review[]>>,
  setActive: React.Dispatch<React.SetStateAction<number>>,
  me: Me,
  returnTo: string | (() => string),
) {
  const patch = (id: string, fn: (r: Review) => Review) => setRows(prev => prev.map(r => (r.id === id ? fn(r) : r)))
  const loginHref = () => `/login?returnTo=${encodeURIComponent(typeof returnTo === 'function' ? returnTo() : returnTo)}`
  const requireLogin = () => {
    if (me) return false
    window.location.href = loginHref()
    return true
  }
  /** Optimistic, and it ROLLS BACK. The endpoint's own `{ liked }` / `{ saved }` is the truth. */
  const toggle = async (r: Review, kind: 'like' | 'save') => {
    const was = kind === 'like' ? r.liked_by_me : r.saved_by_me
    const apply = (v: boolean) => patch(r.id, x => kind === 'like'
      ? { ...x, liked_by_me: v, like_count: Math.max(0, (x.like_count ?? 0) + (v === x.liked_by_me ? 0 : v ? 1 : -1)) }
      : { ...x, saved_by_me: v })
    apply(!was)
    try {
      const res = await fetch(`/api/reviews/${r.id}/${kind}`, { method: 'POST', credentials: 'include' })
      if (res.status === 401) { window.location.href = loginHref(); return }
      if (!res.ok) { apply(was); return }
      const data = await res.json().catch(() => null)
      const confirmed = kind === 'like' ? data?.liked : data?.saved
      if (typeof confirmed === 'boolean') apply(confirmed)
    } catch {
      apply(was)
    }
  }
  /** The phone feed's `followFromFeed`, for the same endpoint, with the same rollback. */
  const follow = async (r: Review) => {
    if (requireLogin()) return
    const setFollowing = (v: boolean) => setRows(prev => prev.map(x => (x.user_id === r.user_id ? { ...x, is_following: v } : x)))
    setFollowing(true)
    try {
      const res = await fetch(`/api/users/${r.user_id}/follow`, { method: 'POST' })
      if (!res.ok) throw new Error('follow_failed')
      const d = await res.json()
      setFollowing(!!d.following)
    } catch {
      setFollowing(false)
    }
  }
  /** Owner-only: delete or hide already happened (the card's own endpoint call); the card leaves the stage. */
  const remove = (id: string) => {
    setRows(prev => {
      const next = prev.filter(r => r.id !== id)
      setActive(a => Math.min(a, Math.max(0, next.length - 1)))
      return next
    })
  }
  return { requireLogin, toggle, follow, remove }
}

export interface ClipStageProps {
  rows: Review[]
  active: number
  setActive: React.Dispatch<React.SetStateAction<number>>
  loading?: boolean
  error?: boolean
  me: Me
  onLike: (r: Review) => void
  onSave: (r: Review) => void
  onFollow: (r: Review) => void
  onRemoved: (id: string) => void
  /** Optional: when given, the rail's comment / share are buttons (the viewer's sheets) instead of links to the clip page. */
  onComment?: (r: Review) => void
  onShare?: (r: Review) => void
  /** Analytics surface of the Ask-Tappy click. */
  surface?: AskTappyPlaceSurface
  /** CSS height of the stage; Explore leaves it to the stylesheet (viewport minus header). */
  stageHeight?: string
}

export function ClipStage({
  rows, active, setActive, loading = false, error = false, me,
  onLike, onSave, onFollow, onRemoved, onComment, onShare, surface = 'explore_desktop', stageHeight,
}: ClipStageProps) {
  const { t } = useTranslation()
  const count = rows.length
  const step = useCallback((delta: number) => {
    setActive(a => Math.min(Math.max(0, count - 1), Math.max(0, a + delta)))
  }, [count, setActive])

  // Keyboard: the arrows are the primary transport on a keyboard.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const el = document.activeElement
      if (el instanceof HTMLInputElement || el instanceof HTMLTextAreaElement) return
      if (e.key === 'ArrowRight') { e.preventDefault(); step(1) }
      if (e.key === 'ArrowLeft') { e.preventDefault(); step(-1) }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [step])

  // Wheel: the reference says SCROLL — a vertical wheel turns the space one clip at a
  // time, and so does a horizontal trackpad gesture. Throttled to one clip per burst.
  const wheelRef = useRef(0)
  const onWheel = useCallback((e: React.WheelEvent) => {
    const d = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY
    if (Math.abs(d) < 8) return
    const now = Date.now()
    if (now - wheelRef.current < 420) return
    wheelRef.current = now
    step(d > 0 ? 1 : -1)
  }, [step])

  // ── Geometry from the real stage size ───────────────────────────────────
  const stageRef = useRef<HTMLDivElement>(null)
  const [box, setBox] = useState({ w: 0, h: 0 })
  useLayoutEffect(() => {
    const el = stageRef.current
    if (!el) return
    const read = () => setBox({ w: el.clientWidth, h: el.clientHeight })
    read()
    if (typeof ResizeObserver === 'undefined') return
    const ro = new ResizeObserver(read)
    ro.observe(el)
    return () => ro.disconnect()
  }, [loading, error, count])
  // Before the first measurement (and in environments with no layout) a nominal stage
  // keeps the cards drawn; the observer corrects it on the next frame.
  const stageW = box.w || 1040
  const stageH = box.h || 900
  // The stage is the MAIN column (932px at 1440 beside the sidebar and the right column);
  // five drawn fits from ~700px up, below that three drawn with a deep cue.
  const mode: 'desktop' | 'tablet' = stageW >= 700 ? 'desktop' : 'tablet'
  const g = GEOMETRY[mode]
  // The reference's proportions: width share of the viewport, capped by the height
  // share so a short window cannot push the card past the fold.
  const cardW = Math.floor(Math.min(stageW * g.widthShare, (stageH * g.heightShare) / 1.555))
  const cardH = Math.floor(cardW * 1.555)
  // Cards are centred at 44% of the stage (the reference's 45% of the viewport once the
  // top bar is counted); the floor sits just under the active card's bottom edge.
  const floorTop = Math.round(stageH * 0.44 + cardH / 2 - 26)

  // ── Drag: the space turns with the pointer, then settles on the nearest clip ──
  const [drag, setDrag] = useState(0)
  const [dragging, setDragging] = useState(false)
  const pointer = useRef<{ id: number; x: number; t: number; moved: boolean } | null>(null)
  const suppressClick = useRef(false)

  const onPointerDown = (e: React.PointerEvent) => {
    if (e.button !== 0 || count < 2) return
    pointer.current = { id: e.pointerId, x: e.clientX, t: Date.now(), moved: false }
  }
  const onPointerMove = (e: React.PointerEvent) => {
    const p = pointer.current
    if (!p || p.id !== e.pointerId) return
    const dx = e.clientX - p.x
    if (!p.moved && Math.abs(dx) < 6) return
    if (!p.moved) {
      p.moved = true
      setDragging(true)
      // Capture keeps the gesture when the pointer leaves the stage; a synthetic event has
      // no pointer to capture and must not throw.
      try { (e.currentTarget as HTMLElement).setPointerCapture?.(e.pointerId) } catch { /* no active pointer */ }
    }
    let prog = Math.max(-1, Math.min(1, dx / Math.max(1, cardW)))
    if ((prog > 0 && active === 0) || (prog < 0 && active === count - 1)) prog *= 0.25
    setDrag(prog)
  }
  const endDrag = (e: React.PointerEvent) => {
    const p = pointer.current
    if (!p || p.id !== e.pointerId) return
    pointer.current = null
    if (!p.moved) return
    const dx = e.clientX - p.x
    const dt = Math.max(1, Date.now() - p.t)
    const fast = Math.abs(dx) / dt > 0.45
    const far = Math.abs(dx) > cardW * 0.22
    setDragging(false)
    setDrag(0)
    if (far || fast) step(dx < 0 ? 1 : -1)
    // The click that ends a drag must not select or pause a card.
    suppressClick.current = true
    setTimeout(() => { suppressClick.current = false }, 0)
  }
  const onClickCapture = (e: React.MouseEvent) => {
    if (suppressClick.current) { e.stopPropagation(); e.preventDefault() }
  }

  const activeReview = rows[active] ?? null
  const drawn = useMemo(() => {
    const out: Array<{ r: Review; index: number; d: number }> = []
    rows.forEach((r, index) => {
      const d = index - active
      if (Math.abs(d) <= DRAWN) out.push({ r, index, d })
    })
    return out
  }, [rows, active])

  return (
  <div
    ref={stageRef}
    className="v3-xp-stage"
    style={stageHeight ? { height: stageHeight, minHeight: 0 } : undefined}
    data-explore-stage
    data-mode={mode}
    data-dragging={dragging ? 'true' : 'false'}
    data-active-index={active}
    data-active-review-id={activeReview?.id ?? ''}
    onWheel={onWheel}
    onPointerDown={onPointerDown}
    onPointerMove={onPointerMove}
    onPointerUp={endDrag}
    onPointerCancel={endDrag}
    onClickCapture={onClickCapture}
  >
    {/* Ambient light from the active clip's own poster. Decorative. */}
    <div
      className="v3-xp-ambient"
      aria-hidden="true"
      data-empty={activeReview?.thumbnail ? 'false' : 'true'}
      style={activeReview?.thumbnail ? { backgroundImage: `url("${activeReview.thumbnail}")` } : undefined}
    />

    {loading && (
      <div className="v3-xp-state"><Loader2 size={26} className="animate-spin" /></div>
    )}
    {!loading && error && (
      <div className="v3-xp-state"><AlertCircle size={34} className="opacity-60" aria-hidden="true" /><p className="text-[13px]">{t('reviews.feedLoadError')}</p></div>
    )}
    {!loading && !error && count === 0 && (
      <>
        <div className="v3-xp-state"><PlayCircle size={34} className="opacity-50" aria-hidden="true" /><p className="text-[13px]">{t('v3.explore.empty')}</p></div>
        {/* The Post CTA must exist on an EMPTY Explore too (26/11/2026: with no clip yet the button vanished and nobody could post the first one).
            Same destination as the shell's Post / Upload. */}
        <Link href="/reviews/new" className="v3-xp-post" data-xp-post aria-label={t('v3.explore.post')}>
          <Plus size={21} strokeWidth={2.25} aria-hidden="true" />
          <span>{t('v3.explore.post')}</span>
        </Link>
      </>
    )}

    {!loading && !error && count > 0 && (
      <>
        {/* The lit floor: pool of light, the platform ellipse, its bright rim. */}
        <div className="v3-xp-floor" data-layer="pool" aria-hidden="true" style={{ top: floorTop - 90, width: cardW * 3.6, height: 260 }} />
        <div className="v3-xp-floor" data-layer="platform" aria-hidden="true" style={{ top: floorTop - 6, width: cardW * 2.4, height: 96 }} />
        <div className="v3-xp-floor" data-layer="rim" aria-hidden="true" style={{ top: floorTop + 52, width: cardW * 3.0, height: 60 }} />

        <div className="v3-xp-space">
          {drawn.map(({ r, index, d }) => {
            const { transform, opacity } = slotTransform(d - drag, g, cardW)
            const role = slotRole(d)
            return (
              <StageCard
                key={r.id}
                review={r}
                role={role}
                me={me}
                style={{ width: cardW, height: cardH, transform, opacity, zIndex: 10 - Math.abs(d), top: '44%' }}
                onSelect={() => setActive(index)}
                onLike={() => onLike(r)}
                onSave={() => onSave(r)}
                onFollow={() => onFollow(r)}
                onRemoved={() => onRemoved(r.id)}
                subject={askSubject(r)}
                onComment={onComment ? () => onComment(r) : undefined}
                onShare={onShare ? () => onShare(r) : undefined}
                surface={surface}
                t={t}
              />
            )
          })}
        </div>

        {count > 1 && (
          <>
            <button type="button" className="v3-xp-nav-btn left-4" onClick={() => step(-1)} disabled={active === 0} aria-label={t('v3.explore.prev')} data-stage-prev>
              <ChevronLeft size={20} aria-hidden="true" />
            </button>
            <button type="button" className="v3-xp-nav-btn right-4" onClick={() => step(1)} disabled={active === count - 1} aria-label={t('v3.explore.next')} data-stage-next>
              <ChevronRight size={20} aria-hidden="true" />
            </button>
          </>
        )}

        {/* Position + progress line, bottom left. */}
        <div className="v3-xp-pos" data-xp-pos>
          <span className="v3-xp-pos-num" data-stage-pos aria-live="polite">{active + 1} / {count}</span>
          <div className="v3-xp-line" aria-hidden="true"><span style={{ width: `${((active + 1) / count) * 100}%` }} data-xp-line /></div>
        </div>

        {/* The Post CTA, bottom centre, in the open floor below the active card.
            The SAME destination as the shell's Post / Upload (`/reviews/new`) — a
            second entry into the one posting flow, never a second flow. Like the
            thumbnails, a plain click reaches it; only the click that ends a drag is
            swallowed by the stage. */}
        <Link href="/reviews/new" className="v3-xp-post" data-xp-post aria-label={t('v3.explore.post')}>
          <Plus size={21} strokeWidth={2.25} aria-hidden="true" />
          <span>{t('v3.explore.post')}</span>
        </Link>

        {/* Thumbnail navigator, bottom right: the clips' own posters. */}
        {count > 1 && (
          <div className="v3-xp-thumbs" role="tablist" aria-label={t('v3.explore.thumbs')} data-xp-thumbs>
            {rows.slice(0, 8).map((r, i) => (
              <button
                key={r.id}
                type="button"
                role="tab"
                className="v3-xp-thumb"
                aria-current={i === active ? 'true' : undefined}
                aria-selected={i === active}
                aria-label={t('v3.explore.goTo', { n: String(i + 1) })}
                onClick={() => setActive(i)}
              >
                {r.thumbnail
                  // eslint-disable-next-line @next/next/no-img-element -- feed poster, any host
                  ? <img src={r.thumbnail} alt="" loading="lazy" />
                  : <span className="v3-xp-thumb-empty" aria-hidden="true">{i + 1}</span>}
              </button>
            ))}
          </div>
        )}
      </>
    )}
  </div>
  )
}

/* ── One clip in the space ─────────────────────────────────────────────────
 *
 * 🚨🚨 THE PLAYBACK CONTRACT LIVES HERE, AND IT IS STRUCTURAL. The player is
 * mounted ONLY on the active card; every other card renders `LinkPoster`. So
 * there is exactly one <video> element on the page. Switching clips unmounts the
 * old player — stronger than pausing it: a paused player can be resumed by a
 * stray event, and a player that does not exist cannot.
 */
function StageCard({
  review: r, role, me, style, onSelect, onLike, onSave, onFollow, onRemoved, onComment, onShare, surface, subject, t,
}: {
  review: Review
  role: 'active' | 'near' | 'far' | 'hidden'
  me: Me
  style: React.CSSProperties
  onSelect: () => void
  onLike: () => void
  onSave: () => void
  onFollow: () => void
  onRemoved: () => void
  onComment?: () => void
  onShare?: () => void
  surface: AskTappyPlaceSurface
  subject: string | null
  t: (key: string, vars?: Record<string, string>) => string
}) {
  const active = role === 'active'
  const repost = useRepost(r.id)
  const [avatarBroken, setAvatarBroken] = useState(false)
  const [menu, setMenu] = useState(false)
  const [expanded, setExpanded] = useState(false)

  // The player expresses pause through `PlaybackSession.onUserPauseToggle()`;
  // the session owns that intent, so autoplay cannot undo a deliberate pause.
  const playerRef = useRef<VideoPlayerHandle>(null)
  const cardRef = useRef<HTMLElement>(null)
  const [userPaused, setUserPaused] = useState(false)
  useEffect(() => { if (!active) { setUserPaused(false); setMenu(false); setExpanded(false) } }, [active])

  // ── The playback strip reads the player's own <video>: time and duration ──
  // Presentation only. It subscribes to the element `VideoPlayer` mounted and never
  // drives playback itself; a link/YouTube clip has no <video> here, so it draws nothing.
  const [clock, setClock] = useState<{ t: number; d: number } | null>(null)
  // The bar is not shown all the time: it appears when the clip comes to the front and on any touch of the card, then fades after 5 s.
  // It stays up while the clip is paused. It is only faded (not unmounted), so it never shifts the layout.
  const [barShown, setBarShown] = useState(false)
  const hideTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)
  const reveal = useCallback(() => {
    setBarShown(true)
    clearTimeout(hideTimer.current)
    hideTimer.current = setTimeout(() => setBarShown(false), 5000)
  }, [])
  useEffect(() => () => clearTimeout(hideTimer.current), [])
  useEffect(() => { if (active && clock) { if (!hideTimer.current) reveal() } else { clearTimeout(hideTimer.current); hideTimer.current = undefined; setBarShown(false) } }, [active, clock !== null, reveal]) // eslint-disable-line react-hooks/exhaustive-deps
  // Per-card volume (0–1), kept across the clip's own re-mounts of <video> while this card is mounted.
  const [volume, setVolume] = useState(1)
  const volumeRef = useRef(1)
  useEffect(() => {
    if (!active) return
    const host0 = cardRef.current
    const vid = host0?.querySelector('video')
    if (vid) vid.volume = volumeRef.current
  }, [active, clock !== null]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    if (!active) { setClock(null); return }
    const host = cardRef.current
    if (!host || typeof MutationObserver === 'undefined') return
    let video: HTMLVideoElement | null = null
    const tick = () => { if (video && Number.isFinite(video.duration) && video.duration > 0) setClock({ t: video.currentTime, d: video.duration }) }
    const attach = () => {
      const v = host.querySelector('video')
      if (!v || v === video) return
      video?.removeEventListener('timeupdate', tick)
      video = v
      v.addEventListener('timeupdate', tick)
      v.addEventListener('loadedmetadata', tick)
      tick()
    }
    attach()
    const mo = new MutationObserver(attach)
    mo.observe(host, { childList: true, subtree: true })

    // A YouTube clip is an iframe, not a <video>: its time and length come over the IFrame Player API (postMessage, no SDK script).
    // We say "listening" until the player starts reporting, then it sends `infoDelivery` with currentTime / duration.
    let ytT = 0, ytD = 0
    const ytFrame = () => host.querySelector<HTMLIFrameElement>('iframe[src*="youtube.com/embed"]')
    const onMsg = (e: MessageEvent) => {
      const f = ytFrame()
      if (!f || e.source !== f.contentWindow || typeof e.data !== 'string') return
      let m: { event?: string; info?: { currentTime?: number; duration?: number } }
      try { m = JSON.parse(e.data) } catch { return }
      if (m.event !== 'infoDelivery' || !m.info) return
      if (typeof m.info.currentTime === 'number') ytT = m.info.currentTime
      if (typeof m.info.duration === 'number' && m.info.duration > 0) ytD = m.info.duration
      if (ytD > 0) setClock({ t: ytT, d: ytD })
    }
    window.addEventListener('message', onMsg)
    const listen = window.setInterval(() => {
      const f = ytFrame()
      if (f && ytD === 0) { try { f.contentWindow?.postMessage(JSON.stringify({ event: 'listening', id: 1, channel: 'widget' }), '*') } catch { /* retried */ } }
    }, 600)
    return () => {
      mo.disconnect(); video?.removeEventListener('timeupdate', tick); video?.removeEventListener('loadedmetadata', tick)
      window.removeEventListener('message', onMsg); window.clearInterval(listen)
    }
  }, [active])

  // The speaker in the bar drives the player's own per-clip mute button (kept in the DOM, hidden by CSS while the bar shows), so there is ONE mute state.
  const muteBtn = () => cardRef.current?.querySelector<HTMLButtonElement>('[data-testid="video-mute-toggle"]') ?? null
  const [soundOff, setSoundOff] = useState(true)
  useEffect(() => {
    if (!active || !clock) return
    const b = muteBtn()
    if (!b) return
    const read = () => setSoundOff(b.getAttribute('aria-pressed') === 'true')
    read()
    const mo = new MutationObserver(read)
    mo.observe(b, { attributes: true, attributeFilter: ['aria-pressed'] })
    return () => mo.disconnect()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [active, clock !== null])
  const toggleSound = () => { reveal(); muteBtn()?.click() }
  // The speaker is a real volume control: the slider sets the clip's volume; 0 mutes and anything above 0 unmutes, through the one mute state.
  const changeVolume = (x: number) => {
    reveal()
    if (!Number.isFinite(x)) return
    const level = Math.max(0, Math.min(1, x))
    volumeRef.current = level
    setVolume(level)
    const v = cardRef.current?.querySelector('video')
    if (v) v.volume = level
    if (level === 0 && !soundOff) muteBtn()?.click()
    else if (level > 0 && soundOff) muteBtn()?.click()
    // YouTube: the unmute path resets the player to 100, so the chosen level is sent after it.
    if (ytFrame()) window.setTimeout(() => ytSend('setVolume', [Math.round(level * 100)]), 80)
  }
  const ytFrame = () => cardRef.current?.querySelector<HTMLIFrameElement>('iframe[src*="youtube.com/embed"]') ?? null
  const ytSend = (func: string, args: unknown[] = []) => {
    try { ytFrame()?.contentWindow?.postMessage(JSON.stringify({ event: 'command', func, args }), '*') } catch { /* frame gone */ }
  }
  const seekTo = (sec: number) => {
    if (!Number.isFinite(sec)) return
    const v = cardRef.current?.querySelector('video')
    if (v) v.currentTime = sec
    else ytSend('seekTo', [sec, true])
    setClock(c => (c ? { ...c, t: sec } : c))
  }

  const togglePause = () => {
    playerRef.current?.onUserPauseToggle()
    // A YouTube clip is paused through its own player (the session only drives a <video>).
    if (ytFrame()) ytSend(userPaused ? 'playVideo' : 'pauseVideo')
    setUserPaused(v => !v)
  }
  const fullscreen = () => {
    const el = cardRef.current
    if (el && typeof el.requestFullscreen === 'function') void el.requestFullscreen().catch(() => {})
  }

  const isMe = !!me && me.id === r.user_id
  const author = r.profiles?.full_name?.trim()
  const avatar = r.profiles?.avatar_url ?? null
  const caption = (r.body ?? '').trim()
  const place = isShareOnlyName(r.place_name) ? null : r.place_name
  const address = (r.place_address ?? '').trim() || null
  const when = ago(r.created_at, t)
  const longCaption = caption.length > 120

  return (
    <article
      ref={cardRef}
      className="v3-xp-card"
      style={style}
      data-explore-card
      data-xp-bar={clock ? 'on' : undefined}
      onPointerMove={active && clock ? reveal : undefined}
      onFocus={active && clock ? reveal : undefined}
      data-role={role}
      data-active={active ? 'true' : 'false'}
      aria-hidden={role === 'hidden' ? true : undefined}
    >
      {/* ── Media ─────────────────────────────────────────────────────── */}
      <div className="absolute inset-0">
        {active && r.content_type === 'video' && !!r.media_url ? (
          <VideoPlayer
            ref={playerRef}
            url={r.media_url as string}
            thumbnail={r.thumbnail ?? undefined}
            sourceType={r.source_type ?? 'upload'}
            sourceUrl={r.source_url ?? undefined}
            active
          />
        ) : (
          <LinkPoster review={r} />
        )}
        <div className={active ? 'v3-xp-scrim' : 'v3-xp-side-scrim'} />
      </div>

      {/* The frame: on a non-active card it brings that clip to the front; on the
          playing one it toggles pause. A button, so it is keyboard-reachable. */}
      <button
        type="button"
        onClick={() => { if (!active) { onSelect(); return } reveal(); if (consumeAudioUnlockTap()) return; togglePause() }}
        aria-label={active ? t('v3.explore.togglePlay') : t('v3.explore.playThis')}
        aria-pressed={active}
        tabIndex={role === 'hidden' ? -1 : 0}
        className="absolute inset-0 z-[5] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset"
        style={{ background: 'transparent' }}
      />

      {active && userPaused && (
        <span aria-hidden="true" className="pointer-events-none absolute left-1/2 top-1/2 z-[6] flex h-16 w-16 -translate-x-1/2 -translate-y-1/2 items-center justify-center rounded-full backdrop-blur" style={{ background: 'rgba(8,9,13,0.55)' }}>
          <Play size={28} className="translate-x-[1px] fill-white text-white" />
        </span>
      )}

      {active ? (
        <>
          {/* ── Creator header: avatar · name · time · Follow · overflow ─────── */}
          <div className="absolute inset-x-0 top-0 z-10 flex items-center gap-3 p-3.5">
            {author ? (
              <Link href={`/users/${r.user_id}`} onClick={e => e.stopPropagation()} aria-label={t('v3.explore.viewAuthor', { name: author })} className="relative z-10 flex min-w-0 items-center gap-2.5 rounded-full focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-white/70">
                <Avatar src={avatar} broken={avatarBroken} onBroken={() => setAvatarBroken(true)} name={author} size={38} />
                <span className="min-w-0">
                  <span className="v3-xp-creator block truncate text-[14.5px] font-semibold leading-tight">{author}</span>
                  <span className="v3-xp-creator-time block text-[12px] leading-tight">{when}</span>
                </span>
              </Link>
            ) : (
              <span className="v3-xp-creator-time text-[12px]">{when}</span>
            )}
            <span className="ml-auto flex items-center gap-1.5">
              {!isMe && !r.is_following && (
                <button type="button" className="v3-xp-follow relative z-10" onClick={e => { e.stopPropagation(); onFollow() }} data-xp-follow>
                  {t('reviews.follow')}
                </button>
              )}
              {!isMe && r.is_following && (
                <span className="v3-xp-follow" data-on="true" data-xp-following>{t('reviews.following')}</span>
              )}
              {/* WP-06 — report this clip / block its creator (signed-in; draws nothing while the flags are off). A block removes the clip from the stage. */}
              {!isMe && me && (
                <span className="relative z-10" onClick={e => e.stopPropagation()}>
                  <SafetyMenu tone="onMedia" report={{ target: 'review', id: r.id }} user={{ id: r.user_id, name: r.profiles?.full_name }} onBlockedChange={b => { if (b) onRemoved() }} />
                </span>
              )}
              {isMe && (
                <span className="relative">
                  <button type="button" className="v3-xp-more relative z-10" onClick={e => { e.stopPropagation(); setMenu(v => !v) }} aria-haspopup="menu" aria-expanded={menu} aria-label={t('v3.explore.more')} data-xp-more>
                    <MoreHorizontal size={20} aria-hidden="true" />
                  </button>
                  {menu && (
                    <span className="v3-xp-menu" role="menu">
                      <button type="button" role="menuitem" data-danger onClick={async e => {
                        e.stopPropagation()
                        if (!confirm(t('reviews.deleteConfirmShort'))) return
                        const res = await fetch(`/api/reviews/${r.id}`, { method: 'DELETE' })
                        if (res.ok) onRemoved()
                        setMenu(false)
                      }}>
                        <Trash2 size={15} aria-hidden="true" /> {t('reviews.deletePost')}
                      </button>
                      <button type="button" role="menuitem" onClick={async e => {
                        e.stopPropagation()
                        const res = await fetch(`/api/reviews/${r.id}`, { method: 'PATCH', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ is_hidden: true }) })
                        if (res.ok) onRemoved()
                        setMenu(false)
                      }}>
                        <EyeOff size={15} aria-hidden="true" /> {t('reviews.hidePost')}
                      </button>
                    </span>
                  )}
                </span>
              )}
            </span>
          </div>

          {/* ── Compact action rail: icon + real count, at the card's right edge ── */}
          <div className="v3-xp-rail">
            <button type="button" className="v3-xp-rail-btn" data-kind="like" data-on={!!r.liked_by_me} onClick={e => { e.stopPropagation(); onLike() }} aria-label={t('v3.explore.like')} aria-pressed={!!r.liked_by_me} data-xp-like>
              <Heart size={24} fill={r.liked_by_me ? 'currentColor' : 'none'} aria-hidden="true" />
              <span data-xp-like-count>{shortCount(r.like_count)}</span>
            </button>
            {onComment ? (
              <button type="button" className="v3-xp-rail-btn" onClick={e => { e.stopPropagation(); onComment() }} aria-label={t('v3.explore.comment')} data-xp-comment>
                <MessageCircle size={24} aria-hidden="true" />
                <span data-xp-comment-count>{shortCount(r.comment_count)}</span>
              </button>
            ) : (
              <Link href={`/reviews/${r.id}`} onClick={e => e.stopPropagation()} className="v3-xp-rail-btn" aria-label={t('v3.explore.comment')} data-xp-comment>
                <MessageCircle size={24} aria-hidden="true" />
                <span data-xp-comment-count>{shortCount(r.comment_count)}</span>
              </Link>
            )}
            {onShare ? (
              <button type="button" className="v3-xp-rail-btn" onClick={e => { e.stopPropagation(); onShare() }} aria-label={t('v3.explore.share')} data-xp-share>
                <Share2 size={24} aria-hidden="true" />
              </button>
            ) : (
              <Link href={`/reviews/${r.id}`} onClick={e => e.stopPropagation()} className="v3-xp-rail-btn" aria-label={t('v3.explore.share')} data-xp-share>
                <Share2 size={24} aria-hidden="true" />
              </Link>
            )}
            {/* One tap reposts the clip to the viewer's own profile (tab "Chia sẻ"); a second tap takes it off. Not on your own clip. */}
            {!isMe && (
              <span className="relative">
                <button type="button" className="v3-xp-rail-btn" data-kind="repost" data-on={repost.reposted} disabled={repost.busy}
                  onClick={e => { e.stopPropagation(); void repost.toggle() }}
                  aria-label={repost.reposted ? t('share.reposted') : t('share.repost')} aria-pressed={repost.reposted} title={repost.reposted ? t('share.repostedDesc') : t('share.repost')} data-xp-repost>
                  <Repeat2 size={24} aria-hidden="true" />
                </button>
                {repost.message !== null && (
                  <span role="status" data-xp-repost-error className="absolute right-full top-1/2 mr-2 w-44 -translate-y-1/2 rounded-lg bg-black/80 px-2.5 py-1.5 text-left text-[11.5px] font-medium leading-snug text-white">
                    {repost.message || t('share.repostFailed')}
                  </span>
                )}
              </span>
            )}
            <button type="button" className="v3-xp-rail-btn" data-kind="save" data-on={!!r.saved_by_me} onClick={e => { e.stopPropagation(); onSave() }} aria-label={t('v3.explore.save')} aria-pressed={!!r.saved_by_me} data-xp-save>
              <Bookmark size={24} fill={r.saved_by_me ? 'currentColor' : 'none'} aria-hidden="true" />
            </button>
          </div>

          {/* ── Bottom zone: caption, location, Ask Tappy, then the playback strip ── */}
          <div className="v3-xp-bottom">
            <div className="pr-12" data-xp-caption-block>
              {caption && (
                <p className="v3-xp-caption text-[15.5px] font-semibold leading-snug" style={expanded ? undefined : { display: '-webkit-box', WebkitLineClamp: 3, WebkitBoxOrient: 'vertical', overflow: 'hidden' }} data-xp-caption>
                  {caption}
                </p>
              )}
              {caption && longCaption && !expanded && (
                <button type="button" className="v3-xp-caption-more relative z-10 mt-0.5 text-[12.5px]" onClick={e => { e.stopPropagation(); setExpanded(true) }} data-xp-caption-more>
                  {t('v3.explore.readMore')}
                </button>
              )}
              {place && (
                <p className="mt-2 flex items-start gap-1.5 text-[13px] leading-snug" data-xp-location>
                  <MapPin size={15} className="mt-0.5 flex-shrink-0 text-white" aria-hidden="true" />
                  <span className="min-w-0">
                    <span className="v3-xp-place font-semibold">{place}</span>
                    {address && <span className="v3-xp-place-addr"> · {address}</span>}
                  </span>
                </p>
              )}
              {SHOW_ASK_ABOUT_CLIP && subject && (
                <Link
                  href={`/chat?q=${encodeURIComponent(t('bridge.promptEntity', { subject }))}&ctx=${encodeURIComponent(r.id)}`}
                  onClick={e => {
                    e.stopPropagation()
                    const ev = askTappyPlaceEvent({ phase: 'click', reviewId: r.id, surface, hasAddress: !!r.place_address?.trim() })
                    track(ev.event_type, ev.metadata)
                  }}
                  className="v3-xp-ask relative z-10 mt-2.5"
                  data-stage-ask
                >
                  <TappyMascot pose="wave" size={20} />
                  {t('v3.explore.askAboutVideo')}
                </Link>
              )}
            </div>
            {clock && (
              <div className="v3-xp-bar relative z-10 mt-3" data-xp-playback data-shown={barShown || userPaused ? 'true' : 'false'} onClick={e => e.stopPropagation()} onPointerDown={e => e.stopPropagation()} onTouchStart={e => e.stopPropagation()}>
                <button type="button" className="v3-xp-play-btn" onClick={e => { e.stopPropagation(); togglePause() }} aria-label={t('v3.explore.togglePlay')} data-xp-pause>
                  {userPaused ? <Play size={17} className="fill-white" aria-hidden="true" /> : <Pause size={17} className="fill-white" aria-hidden="true" />}
                </button>
                <input
                  type="range"
                  className="v3-xp-seek"
                  min={0}
                  max={clock.d}
                  step={0.1}
                  value={Math.min(clock.t, clock.d)}
                  onChange={e => seekTo(Number(e.target.value))}
                  aria-label={t('v3.explore.seek')}
                  style={{ ['--xp-pct' as string]: `${Math.min(100, (clock.t / clock.d) * 100)}%` }}
                  data-xp-seek
                />
                <span className="v3-xp-time" data-xp-time>{mmss(clock.t)} / {mmss(clock.d)}</span>
                <span className="v3-xp-volgroup">
                  <button type="button" className="v3-xp-play-btn" onClick={e => { e.stopPropagation(); toggleSound() }} aria-label={soundOff ? t('video.player.soundOn') : t('video.player.soundOff')} aria-pressed={soundOff} data-xp-sound>
                    {soundOff ? <VolumeX size={17} aria-hidden="true" /> : <Volume2 size={17} aria-hidden="true" />}
                  </button>
                  <input
                    type="range"
                    className="v3-xp-seek v3-xp-vol"
                    min={0}
                    max={1}
                    step={0.05}
                    value={soundOff ? 0 : volume}
                    onChange={e => changeVolume(Number(e.target.value))}
                    aria-label={t('v3.explore.volume')}
                    style={{ ['--xp-pct' as string]: `${(soundOff ? 0 : volume) * 100}%` }}
                    data-xp-volume
                  />
                </span>
                <button type="button" className="v3-xp-play-btn" onClick={e => { e.stopPropagation(); fullscreen() }} aria-label={t('v3.explore.fullscreen')} data-xp-fullscreen>
                  <Maximize2 size={16} aria-hidden="true" />
                </button>
              </div>
            )}
          </div>
        </>
      ) : (
        /* Side card: the creator line, the caption, the place and the like count — read at a glance. */
        <>
          <div className="pointer-events-none absolute inset-x-0 top-0 z-10 p-4">
            {author && (
              <div className="flex items-center gap-2">
                <Avatar src={avatar} broken={avatarBroken} onBroken={() => setAvatarBroken(true)} name={author} size={28} />
                <span className="min-w-0">
                  <span className="v3-xp-side-name block truncate text-[12.5px] font-semibold leading-tight">{author}</span>
                  <span className="v3-xp-side-time block text-[10.5px] leading-tight">{when}</span>
                </span>
              </div>
            )}
            {caption && (
              <p className="v3-xp-side-title mt-5 text-[20px] font-bold leading-[1.15] tracking-[-0.01em]" style={{ display: '-webkit-box', WebkitLineClamp: 3, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
                {caption}
              </p>
            )}
            {place && (
              <p className="v3-xp-side-place mt-3 flex items-start gap-1.5 text-[12px] leading-snug">
                <MapPin size={13} className="mt-0.5 flex-shrink-0" aria-hidden="true" />
                <span className="min-w-0"><span className="block truncate font-semibold">{place}</span>{address && <span className="block truncate opacity-80">{address}</span>}</span>
              </p>
            )}
          </div>
          <p className="v3-xp-side-likes pointer-events-none absolute bottom-4 left-4 z-10 flex items-center gap-1.5 text-[12.5px] font-semibold">
            <Heart size={15} aria-hidden="true" />{shortCount(r.like_count)}
          </p>
        </>
      )}
    </article>
  )
}

/** The creator's picture, or the feed's own initial-letter fallback — also when a real URL fails to load. */
export function Avatar({ src, broken, onBroken, name, size }: { src: string | null; broken: boolean; onBroken: () => void; name: string; size: number }) {
  if (src && !broken) {
    return <Image src={src} alt="" width={size} height={size} onError={onBroken} className="flex-shrink-0 rounded-full object-cover" style={{ width: size, height: size, border: '2px solid rgba(255,255,255,0.5)' }} />
  }
  return (
    <span aria-hidden="true" className="flex flex-shrink-0 items-center justify-center rounded-full font-bold text-white" style={{ width: size, height: size, fontSize: Math.round(size * 0.42), background: 'var(--v3-accent-fill)' }}>
      {name.slice(0, 1).toUpperCase()}
    </span>
  )
}
