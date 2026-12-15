'use client'

// Shared building blocks of the Reviews feed — the types, time/name helpers, and the
// Post / CommentDrawer / ShareModal components used by BOTH the main feed (page.tsx)
// and the profile clip viewer (ProfileTab.tsx). Extracted verbatim from page.tsx:
// Next.js forbids extra named exports from a page file, and ProfileTab (which the
// profile-grid regression test imports) had to move out for exactly that reason.

import { useState, useEffect, useCallback, useRef } from 'react'
import Link from 'next/link'
import Image from '@/components/media/SafeImage'
import ShareMenu from '@/components/share/ShareMenu'
import EmojiInsertButton from '@/components/EmojiInsertButton'
import { recordReviewShare } from '@/lib/share/recordReviewShare'
import { useRepost } from '@/lib/share/useRepost'
import { reviewShareVideoUrl } from '@/lib/share/reviewShareMedia'
import { REPORT_REASONS } from '@/lib/reviews/reportReasons'
import { absoluteUrl } from '@/lib/share/openGraph'
import {
  Heart, MessageCircle, Bookmark, Share2, Repeat2,
  ChevronLeft, ChevronRight, MoreVertical, Trash2, Eye, EyeOff,
  X, Loader2, Plus, AlertCircle, Flag,
} from 'lucide-react'
import { TappyMascot } from '@/components/TappyMascot'
import VideoPlayer, { isFeedAudioUnlocked, type VideoPlayerHandle } from '@/components/explore/VideoPlayer'
import LinkPoster from '@/components/LinkPoster'
import { attachWatchTracker } from '@/lib/explore/behaviorTracker'
import { track } from '@/lib/tracking/tracker'
import { askTappyPlaceEvent } from '@/lib/explore/clipVenueEvidence'
import { useTranslation } from '@/lib/i18n/useTranslation'
import { loginPathFor, currentDestination } from '@/lib/auth/returnTo'
import { useOnlineStatus } from '@/hooks/useOnlineStatus'
import { isShareOnlyPlaceName, reviewShareTitle } from '@/lib/share/reviewShareTitle'
import { SafetyMenu } from '@/components/safety/SafetyMenu'
import { postCardOf } from '@/lib/share/contentCards'
import { useMusicTrack, getPreviewUrl } from '@/modules/music'
import { ReviewMusicCredit } from './ReviewMusicCard'
import { SHOW_MUSIC } from '@/lib/config/product'

/* ─── types ─── */
export interface Profile { full_name: string | null; avatar_url: string | null }
export interface Comment { id: string; body: string; created_at: string; user_id: string; parent_comment_id: string | null; profiles: Profile | null; reactions: Record<string, number>; my_reaction: string | null; hidden_at?: string | null; hidden_by?: string | null }
export interface Review {
  id: string; user_id: string; place_name: string; place_address: string | null
  rating: number; body: string; photos: string[] | null
  like_count: number; comment_count: number; save_count?: number; created_at: string
  liked_by_me: boolean; saved_by_me: boolean; is_following?: boolean; profiles: Profile | null
  content_type?: string | null; media_url?: string | null; thumbnail?: string | null
  source_type?: string | null; source_url?: string | null; hashtags?: string[] | null
  watch_time_avg?: number; score?: number
  /** A LIBRARY soundtrack picked in the composer (`origin: 'attached'`), by reference. */
  music?: { version: number; trackId: string; startSec: number; volume: number; origin?: 'original' | 'attached' } | null
}

// A "share-only" post (clip/photo posted without adding a place) carries a
// sentinel place_name, so it must not show a 📍 chip or count as a hot place.
// Includes the legacy no-diacritic value written by older builds. The set
// itself lives in lib/share/reviewShareTitle.ts, which also keeps the sentinel
// out of the share title; this is the feed's name for the same check.
export const isShareOnlyName = isShareOnlyPlaceName

export function ago(d: string, t: (key: string, vars?: Record<string, string>) => string) {
  const m = Math.floor((Date.now() - new Date(d).getTime()) / 60000)
  if (m < 1) return t('reviews.agoJustNow')
  if (m < 60) return t('reviews.agoMinutes', { n: String(m) })
  if (m < 1440) return t('reviews.agoHours', { n: String(Math.floor(m / 60)) })
  return t('reviews.agoDays', { n: String(Math.floor(m / 1440)) })
}

/* ─── Photo carousel ─── */
// Controlled by the parent Post so the feed's gesture layer (which sits above the
// media and would otherwise swallow horizontal swipes) can drive the image change.
function Carousel({ photos, index, onIndexChange }: { photos: string[]; index: number; onIndexChange: (i: number) => void }) {
  const i = Math.max(0, Math.min(photos.length - 1, index))
  return (
    <div className="absolute inset-0 select-none">
      <Image src={photos[i]} alt="" fill className="object-cover" sizes="100vw" priority={i === 0} />
      <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-transparent to-black/20" />
      {photos.length > 1 && <>
        <div className="absolute top-3 left-1/2 -translate-x-1/2 flex gap-1 z-10">
          {photos.map((_, j) => <div key={j} className={`h-0.5 rounded-full transition-all ${j === i ? 'w-6 bg-white' : 'w-3 bg-white/40'}`} />)}
        </div>
        {i > 0 && <button onClick={() => onIndexChange(i - 1)} className="absolute left-2 top-1/2 -translate-y-1/2 z-10 w-7 h-7 bg-black/40 rounded-full flex items-center justify-center"><ChevronLeft size={16} className="text-white" /></button>}
        {i < photos.length - 1 && <button onClick={() => onIndexChange(i + 1)} className="absolute right-2 top-1/2 -translate-y-1/2 z-10 w-7 h-7 bg-black/40 rounded-full flex items-center justify-center"><ChevronRight size={16} className="text-white" /></button>}
        <span className="absolute top-3 right-3 text-white text-xs bg-black/40 px-1.5 py-0.5 rounded-full z-10">{i + 1}/{photos.length}</span>
      </>}
    </div>
  )
}

/* ─── Comment reactions (free-text keys; must mirror ALLOWED in the reactions API) ─── */
const COMMENT_REACTIONS: { key: string; emoji: string }[] = [
  { key: 'like', emoji: '👍' },
  { key: 'love', emoji: '❤️' },
  { key: 'haha', emoji: '😂' },
  { key: 'wow', emoji: '😮' },
  { key: 'sad', emoji: '😢' },
  { key: 'angry', emoji: '😡' },
]
const reactionEmoji = (key: string) => COMMENT_REACTIONS.find(r => r.key === key)?.emoji || '👍'

/* ─── Comment drawer ─── */
export function CommentDrawer({ review, me, onClose, onAdded, onNavigate }: {
  review: Review; me: string | null; onClose: () => void; onAdded: (id: string, count: number) => void
  /** Moves the host to the next (1) / previous (-1) clip. The full-screen backdrop sits above the
   *  stage and would otherwise swallow every swipe / wheel gesture, so it forwards them here. */
  onNavigate?: (dir: 1 | -1) => void
}) {
  const { t } = useTranslation()
  const [comments, setComments] = useState<Comment[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState(false)
  const [sendError, setSendError] = useState(false)
  const [text, setText] = useState('')
  const [sending, setSending] = useState(false)
  const [replyTo, setReplyTo] = useState<Comment | null>(null)
  const [pickerFor, setPickerFor] = useState<string | null>(null)
  // Local, authoritative count so the header updates the moment a comment is
  // posted or deleted (the review.comment_count prop is a stale snapshot).
  const [count, setCount] = useState(review.comment_count)
  const ref = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const gestureRef = useRef<{ id: number; x: number; y: number } | null>(null)
  const swipedRef = useRef(false)
  const wheelAtRef = useRef(0)

  const loadComments = useCallback(() => {
    setLoadError(false)
    return fetch(`/api/reviews/${review.id}/comments`)
      .then(r => { if (!r.ok) throw new Error('load_failed'); return r.json() })
      .then(d => { setComments(d.comments || []); if (typeof d.count === 'number') setCount(d.count) })
      .catch(() => setLoadError(true))
      .finally(() => setLoading(false))
  }, [review.id])
  useEffect(() => { loadComments() }, [loadComments])

  const del = async (commentId: string) => {
    try {
      const res = await fetch(`/api/reviews/${review.id}/comments?commentId=${commentId}`, { method: 'DELETE' })
      if (!res.ok) return
      const d = await res.json()
      // Deleting a parent cascades to its replies in the DB — mirror that locally.
      setComments(p => p.filter(c => c.id !== commentId && c.parent_comment_id !== commentId))
      const newCount = typeof d.count === 'number' ? d.count : Math.max(0, count - 1)
      setCount(newCount)
      onAdded(review.id, newCount) // keep the feed rail count in sync
    } catch { /* leave the comment in place on failure */ }
  }
  // Owner 21/11/2026: the owner of the post hides (or shows again) a comment under their post. Hidden = not deleted: its author and the owner still see it, others do not (the database enforces it).
  const setHidden = async (commentId: string, hidden: boolean) => {
    try {
      const res = await fetch(`/api/comments/${commentId}/hide`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ hidden }) })
      if (!res.ok) return
      setComments(p => p.map(c => c.id === commentId ? { ...c, hidden_at: hidden ? new Date().toISOString() : null, hidden_by: hidden ? 'owner' : null } : c))
    } catch { /* leave it as it was */ }
  }
  const send = async () => {
    // Anonymous can read comments but must log in to post one.
    // Rendered inside ClipViewer as well as the feed, so the destination is the page we are on.
    if (!me) { window.location.href = loginPathFor(currentDestination()); return }
    if (!text.trim() || sending) return
    setSending(true)
    setSendError(false)
    // One-level threading (web/TikTok parity): replying to a reply attaches to the same top-level
    // thread (its parent), not under the reply itself — so threads never nest deeper than one level.
    const parentId = replyTo ? (replyTo.parent_comment_id ?? replyTo.id) : null
    try {
      const res = await fetch(`/api/reviews/${review.id}/comments`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ body: text.trim(), parentId }) })
      const d = await res.json()
      if (res.ok) {
        setComments(p => [...p, d.comment])
        setText('')
        setReplyTo(null)
        if (typeof d.count === 'number') setCount(d.count)
        onAdded(review.id, d.count)
        setTimeout(() => ref.current?.scrollIntoView({ behavior: 'smooth' }), 100)
      } else {
        setSendError(true)
      }
    } catch {
      setSendError(true)
    } finally {
      setSending(false)
    }
  }
  // One reaction per user: change shifts it, tapping the current one removes it.
  const react = async (commentId: string, key: string) => {
    // Rendered inside ClipViewer as well as the feed, so the destination is the page we are on.
    if (!me) { window.location.href = loginPathFor(currentDestination()); return }
    setPickerFor(null)
    const target = comments.find(c => c.id === commentId)
    if (!target) return
    const removing = target.my_reaction === key
    setComments(p => p.map(c => {
      if (c.id !== commentId) return c
      const reactions = { ...c.reactions }
      if (c.my_reaction) reactions[c.my_reaction] = (reactions[c.my_reaction] || 0) - 1
      if (!removing) reactions[key] = (reactions[key] || 0) + 1
      Object.keys(reactions).forEach(k => { if (reactions[k] <= 0) delete reactions[k] })
      return { ...c, reactions, my_reaction: removing ? null : key }
    }))
    try {
      const res = removing
        ? await fetch(`/api/comments/${commentId}/reactions`, { method: 'DELETE' })
        : await fetch(`/api/comments/${commentId}/reactions`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ reaction: key }) })
      if (!res.ok) throw new Error('react_failed')
    } catch {
      loadComments() // reconcile with the server on failure
    }
  }
  const startReply = (c: Comment) => { setReplyTo(c); setPickerFor(null); setTimeout(() => inputRef.current?.focus(), 50) }
  const replyName = (c: Comment) => c.profiles?.full_name?.split(' ').pop() || t('reviews.anonymous')

  const renderComment = (c: Comment, isReply: boolean) => {
    const n = replyName(c)
    const total = Object.values(c.reactions || {}).reduce((a, b) => a + b, 0)
    const shown = Object.keys(c.reactions || {}).filter(k => c.reactions[k] > 0)
    const av = isReply ? 26 : 32
    return (
      <div key={c.id} className={`flex gap-2.5 ${isReply ? 'ml-10 mt-3' : ''}`}>
        {c.profiles?.avatar_url ? <Image src={c.profiles.avatar_url} alt={n} width={av} height={av} className="rounded-full object-cover flex-shrink-0" style={{ width: av, height: av }} />
          : <div className="rounded-full bg-pink-500 flex items-center justify-center flex-shrink-0 text-white text-xs font-bold" style={{ width: av, height: av }}>{n[0]?.toUpperCase()}</div>}
        <div className="flex-1 min-w-0">
          <p className="text-xs font-semibold text-white">{n} <span className="text-gray-500 font-normal">{ago(c.created_at, t)}</span></p>
          <p className={`text-sm mt-0.5 break-words ${c.hidden_at ? 'text-gray-500 italic' : 'text-gray-300'}`}>{c.body}</p>
          {c.hidden_at && (
            <p className="text-[11px] text-amber-400/80 mt-0.5" data-testid="comment-hidden-note">
              {c.hidden_by === 'owner' ? t(c.user_id === me ? 'reviews.commentHiddenForYou' : 'reviews.commentHiddenOwner') : t('reviews.commentHiddenReview')}
            </p>
          )}
          <div className="flex items-center gap-3 mt-1 relative">
            <button onClick={() => setPickerFor(pickerFor === c.id ? null : c.id)}
              className={`text-xs font-medium transition-colors ${c.my_reaction ? 'text-pink-400' : 'text-gray-500 hover:text-pink-300'}`}>
              {c.my_reaction ? reactionEmoji(c.my_reaction) + ' ' + t('reviews.commentReact') : t('reviews.commentReact')}
            </button>
            <button onClick={() => startReply(c)} className="text-xs font-medium text-gray-500 hover:text-gray-300 transition-colors">{t('reviews.commentReply')}</button>
            {total > 0 && (
              <span className="text-xs text-gray-400 flex items-center gap-0.5">
                {shown.slice(0, 3).map(k => <span key={k}>{reactionEmoji(k)}</span>)}
                <span className="ml-0.5">{total}</span>
              </span>
            )}
            {pickerFor === c.id && (
              <div className="absolute -top-9 left-0 z-10 flex gap-1 bg-[#2a2a2a] rounded-full px-2 py-1.5 shadow-lg border border-gray-700">
                {COMMENT_REACTIONS.map(r => (
                  <button key={r.key} onClick={() => react(c.id, r.key)}
                    className={`text-lg leading-none hover:scale-125 transition-transform ${c.my_reaction === r.key ? 'scale-125' : ''}`}>{r.emoji}</button>
                ))}
              </div>
            )}
          </div>
        </div>
        {c.user_id === me && (
          <button onClick={() => del(c.id)} aria-label={t('reviews.commentDelete')} className="flex-shrink-0 self-start p-1 -mr-1 text-gray-500 hover:text-red-400 transition-colors">
            <Trash2 size={14} />
          </button>
        )}
        {/* the owner of the post can hide / show again a comment of someone else; a hide by the system (reports) is lifted by a moderator only */}
        {me && review.user_id === me && c.user_id !== me && (!c.hidden_at || c.hidden_by === 'owner') && (
          <button onClick={() => setHidden(c.id, !c.hidden_at)} aria-label={t(c.hidden_at ? 'reviews.commentUnhide' : 'reviews.commentHide')} title={t(c.hidden_at ? 'reviews.commentUnhide' : 'reviews.commentHide')}
            className="flex-shrink-0 self-start p-1 text-gray-500 hover:text-amber-300 transition-colors" data-testid="comment-hide-toggle">
            {c.hidden_at ? <Eye size={14} /> : <EyeOff size={14} />}
          </button>
        )}
        {/* WP-06 — report someone else's comment / block its author (signed-in only; draws nothing while the flags are off). */}
        {me && c.user_id !== me && (
          <SafetyMenu className="flex-shrink-0 self-start" report={{ target: 'comment', id: c.id }} user={{ id: c.user_id, name: c.profiles?.full_name }} />
        )}
      </div>
    )
  }

  const topLevel = comments.filter(c => !c.parent_comment_id)
  const repliesByParent = comments.reduce((acc, c) => {
    if (c.parent_comment_id) (acc[c.parent_comment_id] = acc[c.parent_comment_id] || []).push(c)
    return acc
  }, {} as Record<string, Comment[]>)

  return (
    <>
      <div
        className="fixed inset-0 z-40"
        style={onNavigate ? { touchAction: 'none' } : undefined}
        data-comment-backdrop
        onClick={() => { if (swipedRef.current) { swipedRef.current = false; return } onClose() }}
        onPointerDown={onNavigate ? e => { gestureRef.current = { id: e.pointerId, x: e.clientX, y: e.clientY } } : undefined}
        onPointerUp={onNavigate ? e => {
          const g = gestureRef.current
          gestureRef.current = null
          if (!g || g.id !== e.pointerId) return
          const dx = e.clientX - g.x, dy = e.clientY - g.y
          if (Math.max(Math.abs(dx), Math.abs(dy)) < 48) return
          swipedRef.current = true // the click that may follow a drag is not a tap-to-close
          setTimeout(() => { swipedRef.current = false }, 0)
          const d = Math.abs(dy) >= Math.abs(dx) ? dy : dx
          onNavigate(d < 0 ? 1 : -1)
        } : undefined}
        onPointerCancel={onNavigate ? () => { gestureRef.current = null } : undefined}
        onWheel={onNavigate ? e => {
          e.stopPropagation() // the host's own wheel forwarding must not fire a second time
          const d = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY
          if (Math.abs(d) < 8) return
          const now = Date.now()
          if (now - wheelAtRef.current < 420) return
          wheelAtRef.current = now
          onNavigate(d > 0 ? 1 : -1)
        } : undefined}
      />
      <div className="fixed bottom-[60px] left-0 right-0 md:left-1/2 md:-translate-x-1/2 md:w-[390px] z-50 bg-[#1a1a1a] rounded-t-3xl max-h-[60vh] flex flex-col">
        <div className="flex justify-center py-2 flex-shrink-0"><div className="w-8 h-1 bg-gray-600 rounded-full" /></div>
        <div className="flex items-center px-4 pb-3 flex-shrink-0">
          <h3 className="font-semibold text-white flex-1">{t('reviews.commentsTitle', { n: String(count) })}</h3>
          <button onClick={onClose}><X size={20} className="text-gray-400" /></button>
        </div>
        <div className="flex-1 overflow-y-auto px-4 space-y-4 pb-2 min-h-0" onClick={() => pickerFor && setPickerFor(null)}>
          {loading ? <div className="flex justify-center py-6"><Loader2 size={18} className="text-white animate-spin" /></div>
            : loadError ? <div className="flex flex-col items-center gap-2 py-6 text-gray-500"><AlertCircle size={20} className="opacity-60" /><p className="text-sm">{t('reviews.commentsLoadError')}</p></div>
            : topLevel.length === 0 ? <p className="text-center text-gray-500 text-sm py-6">{t('reviews.commentsEmpty')}</p>
            : topLevel.map(c => (
              <div key={c.id}>
                {renderComment(c, false)}
                {(repliesByParent[c.id] || []).map(rep => renderComment(rep, true))}
              </div>
            ))}
          <div ref={ref} />
        </div>
        {sendError && <p className="px-4 text-xs text-red-400 flex-shrink-0">{t('reviews.commentSendError')}</p>}
        {replyTo && (
          <div className="flex items-center justify-between px-4 py-1.5 flex-shrink-0 bg-[#222]">
            <span className="text-xs text-gray-400 truncate">{t('reviews.commentReplyingTo', { name: replyName(replyTo) })}</span>
            <button onClick={() => setReplyTo(null)} className="text-xs text-gray-500 hover:text-gray-300 flex-shrink-0 ml-2">{t('reviews.commentCancelReply')}</button>
          </div>
        )}
        <div className="flex gap-2 px-4 py-3 border-t border-gray-800 flex-shrink-0">
          <EmojiInsertButton inputRef={inputRef} value={text} onChange={setText} maxLength={300} />
          <input ref={inputRef} value={text} onChange={e => setText(e.target.value)} onKeyDown={e => e.key === 'Enter' && send()} placeholder={replyTo ? t('reviews.commentReplyingTo', { name: replyName(replyTo) }) : t('reviews.commentPlaceholder')} maxLength={300}
            className="flex-1 bg-gray-800 text-white placeholder-gray-500 text-sm px-4 py-2 rounded-full focus:outline-none" />
          <button onClick={send} disabled={!text.trim() || sending} className="text-pink-500 font-semibold text-sm disabled:opacity-40">{sending ? <Loader2 size={16} className="animate-spin" /> : t('reviews.commentSend')}</button>
        </div>
      </div>
    </>
  )
}

/* ─── Share modal ─── */
// The Explore feed share sheet. Previously offered only "copy" and a bare
// navigator.share() — which on Windows desktop meant the OS Share Sheet, with
// no Facebook, TikTok or Zalo. It now delegates to the unified menu, and builds
// the canonical URL rather than window.location.origin (which on a preview
// deployment would hand out a non-canonical host).
export function ShareModal({ review, onClose }: { review: Review; onClose: () => void }) {
  const repost = useRepost(review.id)
  return (
    <ShareMenu
      repost={repost}
      url={absoluteUrl(`/reviews/${review.id}`)}
      // The place when there is one, else the caption, else the brand — never the sentinel.
      title={reviewShareTitle(review)}
      // The approved "Chia sẻ với mọi người" sheet (owner UAT 2026-09-28: Explore still showed the
      // old one); its layout is also what Save and TikTok produce.
      variant="post"
      profileName={reviewShareTitle(review)}
      // The post's own card (review / clip, owner pick #1 style) is offered first, the QR card second.
      post={postCardOf(review)}
      // An uploaded clip hands TikTok its own video; a YouTube clip has no file → the card.
      videoUrl={reviewShareVideoUrl(review)}
      open
      onClose={onClose}
      // A completed share becomes a row of the self profile's "Đã share" history.
      onShared={(channel) => { void recordReviewShare(review.id, channel) }}
    />
  )
}

/* ─── Single post (TikTok style) ─── */
export function Post({ r, me, feedType, renderVideo, active = false, showFeedTabs = true, onFeedTypeChange, onLike, onLikeDouble, onSave, onComment, onShare, onDelete, onFollow, onOpenLikes }: {
  r: Review; me: string | null
  // Only the active slide (± 1 neighbour) mounts a real <video>. Off-screen
  // slides render just the thumbnail. iOS Safari caps how many HTMLMediaElements
  // can buffer at once, so mounting every feed video froze the media pipeline —
  // new uploads wouldn't play and scrolling stalled until the tab was reloaded.
  renderVideo: boolean
  // Whether this is THE slide in view — drives play/pause in VideoPlayer.
  active?: boolean
  // The for-you/following/latest switcher only belongs on the main feed — hidden
  // when the same Post powers the profile clip viewer.
  showFeedTabs?: boolean
  feedType: 'for-you' | 'latest' | 'following'; onFeedTypeChange: (ft: 'for-you' | 'latest' | 'following') => void
  onLike: (id: string) => void; onLikeDouble: (id: string) => void; onSave: (id: string) => void
  onComment: (r: Review) => void; onShare: (r: Review) => void; onDelete: (id: string) => void
  // Follow the clip's author straight from the feed (the red "+" on the avatar).
  // Optional: the profile clip viewer doesn't pass it, and without it the "+" is
  // not rendered at all — an inert badge was the bug (WEB-EXPLORE-FOLLOW-002).
  onFollow?: (userId: string) => void
  // Tapping the like COUNT (not the heart) asks the host to show who liked this clip. Optional:
  // without it the count renders exactly as before, as plain text inside the heart's button.
  onOpenLikes?: (r: Review) => void
}) {
  const { t } = useTranslation()
  // S-07 offline state. The feed itself stays readable when the connection drops —
  // only the Ask-Tappy bridge is withheld, because it is the one control here that
  // cannot do anything without the network. Same hook the chat composer uses.
  const online = useOnlineStatus()
  const photos = (r.photos || []).filter(Boolean)
  const isMe = me === r.user_id
  const repost = useRepost(r.id)
  const name = r.profiles?.full_name || t('reviews.anonymous')
  const handle = '@' + name.replace(/\s+/g, '').toLowerCase()
  const [menu, setMenu] = useState(false)
  // F-031 — a non-owner can report someone else's clip/review. The owner sees the
  // delete/hide menu above; a signed-in non-owner sees this. Guests (me === null)
  // see neither: the report route requires an authenticated identity (ADR-026).
  const [reportOpen, setReportOpen] = useState(false)
  const [reporting, setReporting] = useState(false)
  const submitReport = useCallback(async (reason: string) => {
    if (reporting) return
    setReporting(true)
    try {
      const res = await fetch(`/api/reviews/${r.id}/report`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ reason }),
      })
      // report_submitted (F-031). Only the fixed reason enum — never the reported
      // id, author or content. Fires once, on a report the server accepted.
      if (res.ok) track('report', { reason })
      alert(res.ok ? t('reviews.reportThanks') : t('reviews.reportFailed'))
    } catch {
      alert(t('reviews.reportFailed'))
    } finally {
      setReporting(false); setReportOpen(false); setMenu(false)
    }
  }, [r.id, reporting, t])
  const containerRef = useRef<HTMLDivElement>(null)
  const durationRef = useRef<number | null>(null)
  const videoHandleRef = useRef<VideoPlayerHandle>(null)

  // Visibility lifecycle (WEB-EXPLORE-YOUTUBE-001 Phase 1, architecture v3 §6).
  // PlaybackSession owns the policy — the feed only forwards the browser signals.
  // Backgrounding is a SYSTEM pause: it must not set the user's sticky intent, so
  // returning to the tab resumes unless the user themselves paused.
  // Phase 1 scope: this reaches YouTube clips. Uploads declare ownsLifecycle and
  // keep their existing behaviour untouched until Phase 3 (HTMLVideoController).
  useEffect(() => {
    const onVisibility = () => videoHandleRef.current?.onVisibilityChange(!document.hidden)
    const onHide = () => videoHandleRef.current?.onPageHide()
    document.addEventListener('visibilitychange', onVisibility)
    window.addEventListener('pagehide', onHide)
    return () => {
      document.removeEventListener('visibilitychange', onVisibility)
      window.removeEventListener('pagehide', onHide)
    }
  }, [])

  // Attached LIBRARY soundtrack: resolve the track (through /api/music, which
  // serves library rows only) for clips in the render window, then hand its URL
  // to VideoPlayer, which plays it in place of the clip's own audio. An
  // 'original' clip already IS its own audio, so only 'attached' substitutes.
  // Music hidden by default (SHOW_MUSIC, owner decision 2026-09-24): with it off, an attached
  // library soundtrack is not resolved, so the clip plays its OWN embedded audio (F-034 behaviour)
  // and no credit renders. Flip SHOW_MUSIC back to true to restore attached-soundtrack playback.
  const attachedTrackId = SHOW_MUSIC && renderVideo && r.music?.origin === 'attached' ? r.music.trackId : null
  const { track: attachedTrack, loading: attachedLoading } = useMusicTrack(attachedTrackId)
  const attachedSoundUrl = attachedTrack ? getPreviewUrl(attachedTrack) : undefined
  // Known synchronously from the review row — VideoPlayer mutes the video from
  // frame one, BEFORE the track URL resolves (deciding by soundUrl alone left
  // the video unmuted during the fetch gap → double audio). Drops to false when
  // the fetch finishes empty (a track the library no longer serves) → VideoPlayer
  // falls back to the clip's own audio.
  const hasAttachedSound = !!attachedTrackId && (attachedLoading || !!attachedTrack)

  useEffect(() => {
    if (r.content_type !== 'video' || !containerRef.current) return
    return attachWatchTracker(containerRef.current, r.id, () => durationRef.current)
  }, [r.id, r.content_type])

  // ── Feed gestures (TikTok-standard) ──────────────────────────────────
  // Single tap → pause/resume the video. Double tap → like (+ big heart burst
  // + haptic). Telling them apart needs a 300ms wait: a lone tap only pauses
  // once that window passes with no second tap; a second tap inside it cancels
  // the pending pause and likes instead. A gesture layer over the media owns
  // these; the action rail / mute button sit above it and keep their own taps.
  // touchAction:'pan-y' leaves vertical feed-scrolling native.
  const [heartBurst, setHeartBurst] = useState(0)
  const [carIdx, setCarIdx] = useState(0) // current image in a multi-photo post
  const lastTapRef = useRef(0)
  const singleTapTimer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const startPtRef = useRef<{ x: number; y: number } | null>(null)
  const movedRef = useRef(false)

  const buzz = (ms: number) => { try { navigator.vibrate?.(ms) } catch { /* unsupported */ } }
  const cancelPendingTap = () => { if (singleTapTimer.current) { clearTimeout(singleTapTimer.current); singleTapTimer.current = null } }
  useEffect(() => cancelPendingTap, [])

  const doubleTapLike = () => {
    setHeartBurst((b) => b + 1) // always animate, even if already liked
    buzz(20)
    if (!r.liked_by_me) onLikeDouble(r.id) // like-only + optimistic; no re-like if liked
  }

  const onPointerDown = (e: React.PointerEvent) => {
    startPtRef.current = { x: e.clientX, y: e.clientY }
    movedRef.current = false
  }
  const onPointerMove = (e: React.PointerEvent) => {
    const s = startPtRef.current
    if (!s) return
    if (Math.abs(e.clientX - s.x) > 10 || Math.abs(e.clientY - s.y) > 10) movedRef.current = true
  }
  const onPointerUp = (e: React.PointerEvent) => {
    if (movedRef.current) {
      // A drag, not a tap. If it was a mostly-horizontal swipe over a multi-photo
      // post, page the carousel (the gesture layer sits above the Carousel, so it
      // has to forward the swipe itself). Vertical drags stay native feed-scroll.
      const s = startPtRef.current
      if (s && photos.length > 1) {
        const dx = e.clientX - s.x, dy = e.clientY - s.y
        if (Math.abs(dx) > 40 && Math.abs(dx) > Math.abs(dy) * 1.2) {
          setCarIdx(p => dx < 0 ? Math.min(photos.length - 1, p + 1) : Math.max(0, p - 1))
        }
      }
      return
    }
    const now = Date.now()
    if (now - lastTapRef.current < 300) {
      // second tap within the window → double-tap like; drop the pending pause
      lastTapRef.current = 0
      cancelPendingTap()
      doubleTapLike()
    } else {
      // first tap → wait; if no second tap lands, it's a single tap → pause/resume
      lastTapRef.current = now
      cancelPendingTap()
      // ...unless this is the tap that unlocks page audio. Pointer events fire before `click`,
      // so the unlock flag is still false here for exactly that tap. Measured on production
      // 432cc7e: the unlock started the sound and this timer paused the clip 330ms later, which
      // aborted it (`play REJECTED AbortError`) — the reason sound only arrived on tap two.
      // Costs one tap per session, only while sound is locked; every later tap pauses as before.
      if (!isFeedAudioUnlocked()) return
      singleTapTimer.current = setTimeout(() => {
        singleTapTimer.current = null
        // Feed expresses INTENT to the session; it never commands a player or
        // branches on the provider. Works identically for uploads and YouTube —
        // YouTube clips were unpausable before this (WEB-EXPLORE-YOUTUBE-001).
        videoHandleRef.current?.onUserPauseToggle()
      }, 300)
    }
  }

  return (
    <div ref={containerRef} className="relative w-full h-dvh flex-shrink-0 snap-start bg-black overflow-hidden">
      {/* BG */}
      {r.content_type === 'video' && r.media_url
        ? (renderVideo
            ? <VideoPlayer
                ref={videoHandleRef}
                url={r.media_url}
                thumbnail={r.thumbnail ?? undefined}
                sourceType={r.source_type ?? 'upload'}
                sourceUrl={r.source_url ?? undefined}
                active={active}
                hasSound={hasAttachedSound}
                soundUrl={attachedSoundUrl}
                soundVolume={r.music?.volume ?? 1}
                onDurationKnown={d => { durationRef.current = d }}
              />
            // Off-screen: thumbnail only, no <video> element (frees iOS media slots)
            : <div className="absolute inset-0 bg-black">
                <LinkPoster review={r} />{/* off-screen slide: poster only, never blank */}
                <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-transparent to-black/20 pointer-events-none" />
              </div>)
        : photos.length > 0
        ? <Carousel photos={photos} index={carIdx} onIndexChange={setCarIdx} />
        : <div className="absolute inset-0 bg-gradient-to-br from-gray-900 to-black" />}

      {/* Gesture layer — single-tap pause / double-tap like. Sits above the
          media but below the carousel nav (z-10) and the action rail (z-20). */}
      <div
        className="absolute inset-0 z-[5]"
        style={{ touchAction: 'pan-y' }}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={() => { movedRef.current = true; cancelPendingTap() }}
      />

      {/* Big heart burst on double-tap (key remount replays the animation) */}
      {heartBurst > 0 && (
        <div key={heartBurst} className="pointer-events-none absolute inset-0 z-30 flex items-center justify-center">
          <Heart size={112} className="fill-[#fe2c55] text-[#fe2c55] drop-shadow-2xl animate-heart-pop" />
        </div>
      )}

      {/* Top: for you / following */}
      <div className="absolute top-0 left-0 right-0 z-20 pt-12 px-4 flex items-center justify-center gap-6">
        {showFeedTabs && <>
          {/* "Đăng bài" — owner-approved Explore header entry point to the composer.
              An ACTION, not a feed filter: always full-opacity, never shows the
              selected-tab underline. Mobile only (md:hidden) because the desktop
              sidebar already carries the same CTA. */}
          <Link href="/reviews/new" className="text-xs font-medium text-white md:hidden">{t('reviews.sidebarPost')}</Link>
          <button onClick={() => onFeedTypeChange('following')} className={`text-xs font-medium ${feedType === 'following' ? 'text-white font-bold border-b-2 border-white pb-0.5' : 'text-white/60'}`}>{t('reviews.tabFollowing')}</button>
          <button onClick={() => onFeedTypeChange('for-you')} className={`text-xs font-medium ${feedType === 'for-you' ? 'text-white font-bold border-b-2 border-white pb-0.5' : 'text-white/60'}`}>{t('reviews.tabForYou')}</button>
          <button onClick={() => onFeedTypeChange('latest')} className={`text-xs font-medium ${feedType === 'latest' ? 'text-white font-bold border-b-2 border-white pb-0.5' : 'text-white/60'}`}>{t('reviews.tabLatest')}</button>
        </>}
        {isMe && (
          <div className="absolute right-4 top-12">
            <button onClick={() => setMenu(v => !v)} className="w-8 h-8 flex items-center justify-center">
              <MoreVertical size={20} className="text-white drop-shadow" />
            </button>
            {menu && (
              <>
                <div className="fixed inset-0 z-30" onClick={() => setMenu(false)} />
                <div className="absolute right-0 top-9 z-40 bg-[#1a1a1a] border border-gray-700 rounded-2xl overflow-hidden w-40 shadow-2xl">
                  <button onClick={async () => { if (!confirm(t('reviews.deleteConfirmShort'))) return; const res = await fetch(`/api/reviews/${r.id}`, { method: 'DELETE' }); if (res.ok) { onDelete(r.id) } setMenu(false) }}
                    className="flex items-center gap-3 w-full px-4 py-3 text-red-400 text-sm font-medium hover:bg-gray-800">
                    <Trash2 size={15} /> {t('reviews.deletePost')}
                  </button>
                  <button onClick={async () => { const res = await fetch(`/api/reviews/${r.id}`, { method: 'PATCH', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ is_hidden: true }) }); if (res.ok) { onDelete(r.id) } setMenu(false) }}
                    className="flex items-center gap-3 w-full px-4 py-3 text-gray-300 text-sm font-medium hover:bg-gray-800 border-t border-gray-800">
                    <EyeOff size={15} /> {t('reviews.hidePost')}
                  </button>
                </div>
              </>
            )}
          </div>
        )}
        {!isMe && me && (
          <div className="absolute right-4 top-12">
            <button onClick={() => { setReportOpen(v => !v) }} aria-label={t('reviews.report')} className="w-8 h-8 flex items-center justify-center">
              <MoreVertical size={20} className="text-white drop-shadow" />
            </button>
            {reportOpen && (
              <>
                <div className="fixed inset-0 z-30" onClick={() => setReportOpen(false)} />
                <div className="absolute right-0 top-9 z-40 bg-[#1a1a1a] border border-gray-700 rounded-2xl overflow-hidden w-52 shadow-2xl">
                  <div className="flex items-center gap-2 px-4 py-3 text-gray-400 text-xs font-medium border-b border-gray-800">
                    <Flag size={13} /> {t('reviews.report')}
                  </div>
                  {REPORT_REASONS.map(reason => (
                    <button key={reason} disabled={reporting} onClick={() => submitReport(reason)}
                      className="flex items-center w-full px-4 py-2.5 text-gray-200 text-sm hover:bg-gray-800 disabled:opacity-50 border-t border-gray-900 first:border-t-0">
                      {t(`reviews.reportReason.${reason}`)}
                    </button>
                  ))}
                </div>
              </>
            )}
          </div>
        )}
      </div>

      {/* Right actions (TikTok style) */}
      <div className="absolute right-3 bottom-24 z-20 flex flex-col items-center gap-5">
        {/* Avatar */}
        <div className="relative mb-1">
          <Link href={`/users/${r.user_id}`}>
            {r.profiles?.avatar_url
              ? <Image src={r.profiles.avatar_url} alt={name} width={48} height={48} className="w-12 h-12 rounded-full ring-2 ring-white object-cover" />
              : <div className="w-12 h-12 rounded-full bg-gradient-to-br from-pink-500 to-purple-600 ring-2 ring-white flex items-center justify-center text-white font-bold">{name[0]?.toUpperCase()}</div>}
          </Link>
          {/* Follow the author. WEB-EXPLORE-FOLLOW-002: this used to be a bare
              <div> with no handler, so tapping it did nothing. Hidden once the
              author is followed and on your own posts — same as the web's other
              follow affordances. */}
          {onFollow && !isMe && !r.is_following && (
            <button
              type="button"
              aria-label={t('reviews.follow')}
              onClick={e => { e.preventDefault(); e.stopPropagation(); onFollow(r.user_id) }}
              className="absolute -bottom-2 left-1/2 -translate-x-1/2 w-5 h-5 bg-[#fe2c55] rounded-full flex items-center justify-center active:scale-90 transition-transform"
            >
              <Plus size={12} className="text-white" strokeWidth={3} />
            </button>
          )}
        </div>

        {/* Like */}
        <RAction
          icon={<Heart size={28} className={r.liked_by_me ? 'fill-[#fe2c55] text-[#fe2c55]' : 'text-white'} />}
          label={r.like_count}
          onClick={() => onLike(r.id)}
          onLabelClick={onOpenLikes ? () => onOpenLikes(r) : undefined}
          labelAriaLabel={t('reviews.likesOpen')}
          iconAriaLabel={r.liked_by_me ? t('reviews.unlikeAction') : t('reviews.likeAction')}
        />
        {/* Comment */}
        <RAction icon={<MessageCircle size={26} className="text-white" />} label={r.comment_count} onClick={() => onComment(r)} />
        {/* Save */}
        <RAction icon={<Bookmark size={24} className={r.saved_by_me ? 'fill-amber-400 text-amber-400' : 'text-white'} />} label={t('reviews.railSave')} onClick={() => onSave(r.id)} />
        {/* Share */}
        <RAction icon={<Share2 size={24} className="text-white" />} label={t('reviews.railShare')} onClick={() => onShare(r)} />
        {/* Repost: one tap puts the clip on the viewer's own profile (tab "Chia sẻ"); a second tap takes it off. Not on your own clip. */}
        {!isMe && (
          <div className="relative flex flex-col items-center" data-repost-action>
            <RAction
              icon={<Repeat2 size={26} className={repost.reposted ? 'text-[#4ade80]' : 'text-white'} />}
              label={repost.reposted ? t('reviews.railReposted') : t('reviews.railRepost')}
              onClick={() => { if (!repost.busy) void repost.toggle() }}
              iconAriaLabel={repost.reposted ? t('share.reposted') : t('share.repost')}
            />
            {repost.message !== null && (
              <span role="status" data-repost-error className="absolute right-full top-0 mr-2 w-44 rounded-lg bg-black/80 px-2.5 py-1.5 text-left text-[11.5px] font-medium leading-snug text-white">
                {repost.message || t('share.repostFailed')}
              </span>
            )}
          </div>
        )}
      </div>

      {/* Bottom info */}
      <div className="absolute bottom-20 left-3 right-20 z-20">
        <Link href={`/users/${r.user_id}`}>
          <p className="text-white font-bold text-[15px] mb-1 drop-shadow truncate">{handle}</p>
        </Link>
        {r.body ? <p className="text-white text-sm leading-snug line-clamp-3 drop-shadow">{r.body}</p> : null}
        {/* The library soundtrack's credit (artist · licence). Attribution is the licence's
            condition, so it sits with the caption; it is a label, not a "use this sound" CTA. */}
        {SHOW_MUSIC && r.music?.origin === 'attached' && <ReviewMusicCredit trackId={r.music.trackId} />}
        {!isShareOnlyName(r.place_name) && (
          <>
            <p className="text-white/70 text-xs mt-1.5 flex items-center gap-1">
              <span className="text-sm">📍</span> {r.place_name}
              {r.rating > 0 && <span className="ml-2 text-amber-400">{'★'.repeat(r.rating)}</span>}
            </p>

            {/* ── Ask Tappy — the ONE thing V3 adds to Explore (OD-2 / IA-5) ────
                It sits here, under the caption and the place, exactly where the
                approved layout puts it — NOT in the action rail. On the rail it
                would have been the largest, brightest control on the surface,
                outweighing like/comment/share; those are Explore's own identity
                and this pass does not touch them.

                🚨 It carries WHAT THE ITEM IS, never what the user wants. The
                prompt names the place and asks about it; it does not decide the
                intent, because this text arrives in the thread as if the user
                had typed it themselves.

                🚨 It shares this `isShareOnlyName` guard with the place line for
                a reason: no place, no subject. A bridge built from an empty name
                would look like a working button and open a thread about nothing.
                Same rule as Home's "Dành cho bạn" — no source, no affordance.

                🔑 `ctx=<review id>` NAMES THE CLIP (audit 2026-09-12). The prompt
                alone reached the route as a bare name, so with no GPS the place
                search honestly asked "khu vực nào?" — to someone looking at the
                place. The id lets the route read this row's own place name,
                address and caption under the caller's RLS; the visible question
                is exactly what it was. */}
            {online ? (
              <Link
                href={`/chat?q=${encodeURIComponent(t('bridge.promptEntity', { subject: r.place_name }))}&ctx=${encodeURIComponent(r.id)}`}
                onClick={e => {
                  e.stopPropagation()
                  // Measured (2026-09-12): the click, by surface. The verdict arrives from the
                  // chat route as phase `target` on the same event, joined by review_id.
                  const ev = askTappyPlaceEvent({ phase: 'click', reviewId: r.id, surface: 'feed', hasAddress: !!r.place_address?.trim() })
                  track(ev.event_type, ev.metadata)
                }}
                /* min-h-[44px] is not decoration. Cross-screen invariant 5 puts the floor at
                   44x44, and this control sits on a surface where every neighbouring tap
                   scrolls the feed — an undersized target here mis-fires into a swipe.
                   focus-visible is required by the same invariant: the feed is fully
                   keyboard-reachable and an invisible focus ring is an invisible control. */
                className="mt-2.5 inline-flex min-h-[44px] items-center gap-1.5 rounded-full px-4 py-2.5 text-[13px] font-semibold text-white transition-transform active:scale-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-white focus-visible:ring-offset-2 focus-visible:ring-offset-black"
                style={{ background: 'var(--v3-accent-fill)' }}
              >
                <TappyMascot pose="wave" size={22} />
                {t('reviews.askAboutPlace')}
              </Link>
            ) : (
              /* ── Offline (S-07 states) ───────────────────────────────────────
                 The spec is precise: cached items stay READABLE and the ask
                 affordance is DISABLED. So the caption, the place and the whole
                 feed below are untouched — only this one control stops.

                 It is dimmed AND says why. Dimming alone would leave the reason
                 carried by colour, which cross-screen invariant 6 forbids, and
                 a user who cannot see the difference would tap a dead control.

                 `aria-disabled` on an element with no href keeps it announced
                 but inert, matching how the chat composer withholds Send. */
              <span
                data-testid="ask-tappy-offline"
                aria-disabled="true"
                className="mt-2.5 inline-flex min-h-[44px] cursor-not-allowed items-center gap-1.5 rounded-full px-4 py-2.5 text-[13px] font-semibold text-white/60"
                style={{ background: 'var(--v3-accent-fill)', opacity: 0.45 }}
              >
                <TappyMascot pose="wave" size={22} />
                {t('reviews.askAboutPlace')}
              </span>
            )}
            {!online && (
              <p role="status" className="mt-1.5 text-[11px] text-white/60">
                {t('reviews.askOfflineReason')}
              </p>
            )}
          </>
        )}
      </div>
    </div>
  )
}

// `onLabelClick` splits the rail item into TWO controls: the icon keeps the primary action, the
// label becomes its own button. Only the Like item passes it — tapping "3" must open the like
// list, not toggle the like, and the two used to be a single <button> so the number inherited the
// heart's job. A <button> may not contain a <button>, so the wrapper drops to a <div> in that
// case; without the split the markup is byte-for-byte what it always was.
function RAction({ icon, label, onClick, onLabelClick, labelAriaLabel, iconAriaLabel }: {
  icon: React.ReactNode
  label?: string | number
  onClick?: () => void
  onLabelClick?: () => void
  labelAriaLabel?: string
  iconAriaLabel?: string
}) {
  const labelClass = 'text-white text-xs font-semibold drop-shadow-md'

  if (label !== undefined && onLabelClick) {
    return (
      <div className="flex flex-col items-center gap-1">
        {/* 🔑 `iconAriaLabel` is required here, not decoration. Unsplit, this button's accessible
            name came from the count text it wrapped ("3"); split, it is icon-only and would have
            NO name at all — the split would have quietly cost a screen reader the control. */}
        <button type="button" aria-label={iconAriaLabel} onClick={onClick} className="active:scale-90 transition-transform">{icon}</button>
        <button
          type="button"
          aria-label={labelAriaLabel}
          onClick={e => { e.preventDefault(); e.stopPropagation(); onLabelClick() }}
          // 🚨 Measured on production at 375×812: this button was 5×16 = 77px², because its label
          // is a single character and a button shrink-wraps its text. The next smallest control on
          // the rail was 784px². It failed WCAG 2.2's 24×24 minimum by a wide margin, so the like
          // list was effectively unreachable by thumb on the platform this feed is built for.
          //
          // The hit area grows; the glyph does not. 44 wide because nothing sits beside it, and 24
          // tall rather than 44 DELIBERATELY: the heart is 4px above (`gap-1`), and a taller box
          // would start swallowing taps meant for it — trading one broken target for a worse one.
          className={`${labelClass} min-w-[44px] min-h-[24px] flex items-center justify-center active:scale-90 transition-transform`}
        >
          {label}
        </button>
      </div>
    )
  }

  return (
    <button onClick={onClick} className="flex flex-col items-center gap-1 active:scale-90 transition-transform">
      {icon}
      {label !== undefined && <span className={labelClass}>{label}</span>}
    </button>
  )
}
