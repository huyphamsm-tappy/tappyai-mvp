import { createClient } from '@/lib/supabase/server'
import { getRequestUser } from '@/lib/auth/getRequestUser'
import { publishableFilter } from '@/lib/safety/gate/publicationAccess'
import { authorModerationPayload } from '@/lib/safety/gate/authorNotice'
import { decidePublication } from '@/lib/safety/gate/publishDecision'
import { stripUnservableMedia } from '@/lib/media/servableMedia'
import { NextRequest, NextResponse } from 'next/server'
import { rebuildProfile } from '@/lib/preferences/profileCache'
import { gone } from '@/lib/http/gone'
import { clientIp } from '@/lib/security/rateLimit'
import { publicDailyRateLimit } from '@/lib/security/publicRateLimit'
import { isAcceptableVideoDuration, MAX_VIDEO_DURATION_ACCEPT_SEC } from '@/lib/config/product'
import { searchParam } from '@/lib/http/searchParams'
import { requestLocale } from '@/lib/i18n/requestLocale'
import { serverMessage } from '@/lib/i18n/serverMessages'
import { refuseAnonymousSocialWrite } from '@/lib/auth/socialWriteAccess'
import { getAccountRestriction, accountRestrictionMessage, accountRestrictionCode, accountRestrictionStatus } from '@/lib/account/accountStatus'
import { refuseIneligible } from '@/lib/account/requireEligibleUser'
import { getTrack } from '@/modules/music/server'
import { createAdminClient } from '@/lib/supabase/admin'
import { exploreVideoPipelineEnabled } from '@/lib/media/video/flags'
import { claimVideoForPost, inspectVideoForPost, parseVideoAssetId, videoPostDepsFromEnv, type VideoPostFailure } from '@/lib/media/video/publishPost'
import { notifyFollowersOfPost } from '@/lib/notifications/friendPost'
import { refuseUnsafeText } from '@/lib/safety/autoModeration/http'
import { checkPostMediaFields } from '@/lib/reviews/postMediaFields'
import { isYouTubeEmbeddable } from '@/lib/links/resolve'
import { canonicalYouTubeUrl } from '@/lib/links/platforms'

const MUSIC_PAYLOAD_VERSION = 1

interface ReviewMusic {
  version: number
  trackId: string
  startSec: number
  volume: number
  // 'attached' = a soundtrack picked from the Music LIBRARY: the feed mutes the clip's
  // own audio and plays the track over it. ('original' — a clip's own audio registered
  // as a reusable sound — is the retired reuse path and is never written any more.)
  origin?: 'original' | 'attached'
}

// Daily cap: 20 posts/day/IP via the shared limiter (lib/security/rateLimit) —
// one implementation for every daily-capped route instead of per-route Maps.
const DAILY_POST_LIMIT = 20

// GET /api/reviews?placeId=ChIJxxx  → list visible reviews for a place
export async function GET(req: NextRequest) {
  const placeId = searchParam(req, 'placeId')
  if (!placeId) return NextResponse.json({ error: 'missing_fields', message: serverMessage('validation.missingFields', requestLocale(req)) }, { status: 400 })

  const supabase = createClient()
  const { data, error } = await supabase
    .from('reviews')
    .select('id, user_id, place_name, rating, body, created_at, is_verified, like_count, photos, profiles(full_name, avatar_url)')
    .eq('place_id', placeId)
    .eq('is_hidden', false)
    // Content safety gate — never serve content the gate has not published.
    // Legacy rows (publication_state NULL) predate the gate and keep the exact
    // visibility they had before it existed.
    .or(publishableFilter())
    .order('created_at', { ascending: false })
    .limit(50)

  if (error) return NextResponse.json({ error: 'load_failed', message: serverMessage('review.loadFailed', requestLocale(req)) }, { status: 500 })

  const avg = data && data.length > 0
    ? (() => { const rated = data.filter(r => r.rating > 0); return rated.length > 0 ? rated.reduce((s, r) => s + r.rating, 0) / rated.length : null })()
    : null

  return NextResponse.json({
    // Same boundary rule as the feed — see stripUnservableMedia.
    reviews: (data || []).map(stripUnservableMedia),
    avg_rating: avg ? Math.round(avg * 10) / 10 : null,
    count: data?.length || 0,
  })
}

// POST /api/reviews  → create review (community — no booking required)
// If user has a past booking at this place, is_verified = true (badge)
export async function POST(req: NextRequest) {
  // 4/12/2026 (security audit): the shared store, not a per-instance counter, so many instances do not multiply the daily allowance.
  if (!(await publicDailyRateLimit(`reviews:${clientIp(req)}`, DAILY_POST_LIMIT)).ok) {
    return NextResponse.json({ error: 'rate_limit', message: serverMessage('rate.postLimit', requestLocale(req), { n: DAILY_POST_LIMIT }) }, { status: 429 })
  }

  const { user, supabase } = await getRequestUser(req)
  if (!user) return NextResponse.json({ error: 'unauthorized', message: serverMessage('review.signInToReview', requestLocale(req)) }, { status: 401 })
  // B17 — an anonymous session is authenticated but is not an account; social writes need one.
  const anonRefusal = refuseAnonymousSocialWrite(req, user)
  if (anonRefusal) return anonRefusal

  // Module 08 §4 — a suspended account cannot post content. Checked before the
  // body is parsed and before any upload work, so a blocked post costs nothing.
  const restriction = await getAccountRestriction(supabase, user.id)
  if (restriction.blocked) {
    return NextResponse.json(
      { error: accountRestrictionMessage(restriction), code: accountRestrictionCode(restriction.reason!) },
      // 503 when the status could not be READ (R-4) — retryable, and not a verdict on the user.
      { status: accountRestrictionStatus(restriction.reason!) }
    )
  }

  // V3 User Data Foundation — posting content is product functionality, so it
  // is 18+. Same position as the suspension gate: before the body is parsed and
  // before any upload work, so a refused post costs nothing.
  const ageRefusal = await refuseIneligible(req, supabase)
  if (ageRefusal) return ageRefusal

  let placeId: string, placeName: string, placeAddress: string, rating: number, body: string, photos: string[]
  let media_url: string, thumbnail: string, content_type: string, source_type: string, source_url: string, hashtags: string[]
  let videoDuration = 0
  // Explore video pipeline: a post may carry a processed, approved video by id. ONLY read while EXPLORE_VIDEO_PIPELINE_ENABLED is on; with the flag off the field is ignored
  // and this route behaves exactly as it always has.
  let videoAssetRaw: unknown
  // A soundtrack from the Music LIBRARY (Phase 7). The client sends {trackId, startSec, volume};
  // only the id is trusted after the library check below. A clip's OWN audio is unaffected.
  let music: ReviewMusic | null = null
  try {
    const b = await req.json()
    placeId = b.placeId?.trim()
    placeName = b.placeName?.trim()
    placeAddress = b.placeAddress?.trim() || ''
    rating = Number(b.rating)
    body = b.body?.trim() || ''
    photos = Array.isArray(b.photos) ? b.photos.filter((u: unknown) => typeof u === 'string').slice(0, 6) : []
    media_url = b.media_url?.trim() || ''
    thumbnail = b.thumbnail?.trim() || ''
    content_type = b.content_type?.trim() || 'photo'
    source_type = b.source_type?.trim() || 'upload'
    source_url = b.source_url?.trim() || ''
    // Whatever shape of YouTube link the client sent is stored as `watch?v=<id>` (every client, old versions included, reads that).
    if (source_type === 'youtube' && source_url) source_url = canonicalYouTubeUrl(source_url) ?? source_url
    hashtags = Array.isArray(b.hashtags) ? b.hashtags.filter((t: unknown) => typeof t === 'string').slice(0, 10) : []
    videoDuration = Number(b.duration) || 0
    if (exploreVideoPipelineEnabled()) videoAssetRaw = b.videoAssetId
    if (b.music) {
      const trackId = typeof b.music.trackId === 'string' ? b.music.trackId.trim() : ''
      if (!trackId) throw new Error('invalid music')
      const startSec = Math.max(0, Number(b.music.startSec) || 0)
      const volume = Math.min(1, Math.max(0, Number(b.music.volume) || 1))
      music = { version: MUSIC_PAYLOAD_VERSION, trackId, startSec, volume, origin: 'attached' }
    }
    if (!placeId || !placeName) throw new Error('missing fields')
    if (!body && photos.length === 0 && !media_url && (videoAssetRaw === undefined || videoAssetRaw === null || videoAssetRaw === '')) throw new Error('need body or photos or media')
    if (rating && (rating < 1 || rating > 5 || !Number.isInteger(rating))) throw new Error('invalid rating')
    if (body.length > 1000) throw new Error('body too long')
  } catch {
    return NextResponse.json({ error: 'empty_post', message: serverMessage('review.contentRequired', requestLocale(req)) }, { status: 400 })
  }

  // Automatic moderation (Vietnam-law rules), BEFORE any claim or write below: the caption, the hashtags and the place text must pass, or nothing is stored.
  const moderationRefusal = await refuseUnsafeText(req, user.id, 'review', [body, placeName, placeAddress, ...hashtags])
  if (moderationRefusal) return moderationRefusal

  // Confirm the referenced track still exists (no DB-level FK to Music by
  // design — validated here via the Music Module's own public API). Sound model
  // (canonical, TikTok-style): EVERY Sound — licensed music, a clip's original
  // sound, or user-created — is reusable by reference; attaching only ever
  // stores the SoundID (trackId), never duplicates audio between videos.
  // The clients pre-validate duration for UX, but they are not the authority on what gets stored.
  // This is a bound on the SUBMITTED duration, not a measurement of the object — the server never
  // decodes the file, so a client could still under-report. Probing the object would mean a
  // transcoding pipeline, which is far more machinery than this rule is worth. A clip is only
  // rejected when the client itself declares a length past the ceiling; 0/absent stays allowed
  // because plenty of posts carry no video at all.
  if (videoDuration > 0 && !isAcceptableVideoDuration(videoDuration)) {
    return NextResponse.json(
      { error: 'video_too_long', message: serverMessage('media.videoTooLongSec', requestLocale(req), { n: MAX_VIDEO_DURATION_ACCEPT_SEC }) },
      { status: 400 }
    )
  }

  // 🚨 THE ONE PLACE THAT DECIDES WHAT A CLIP MAY ATTACH. `getTrack` is the Music Module's
  // server read and it returns ONLY library rows (`music_type` royalty_free / licensed,
  // active). A user's clip audio ("original sound"), a removed track or a made-up id all
  // resolve to null here and the post is refused with 410 — the same answer F-024 gave every
  // borrowed-sound attempt, because that is exactly what a non-library id is. The reuse path
  // (one user taking another user's clip audio) stays withdrawn; the licensed library is back.
  if (music) {
    const track = await getTrack(music.trackId)
    if (!track) return gone('music-reuse:attach-sound')
  }

  // ── Explore video: the post carries a processed, approved video ────────────
  // (flag on AND a videoAssetId in the body; otherwise none of this runs.) The video must be the caller's own, ready and approved; a retry of a post that already exists answers
  // with that post and writes nothing. The claim itself (promote + publish) happens below, after every other check passed.
  let videoPost: { assetId: string; resumeReviewId: string | null } | null = null
  const parsedVideo = parseVideoAssetId(videoAssetRaw)
  if (!parsedVideo.ok) {
    return NextResponse.json({ error: 'invalid_video', message: serverMessage('video.notAvailable', requestLocale(req)) }, { status: 400 })
  }
  const videoDeps = parsedVideo.id ? videoPostDepsFromEnv(req) : null
  // Every URL the post carries (photos, media, poster, link) must be an https address of a public host or our own placeholder, and a link post must really
  // belong to its provider. On the video pipeline the server replaces media_url / source_* with its own facts at the claim, so only what it keeps is checked.
  const serverOwnsMedia = !!(parsedVideo.id && videoDeps)
  const mediaCheck = checkPostMediaFields({
    photos, thumbnail,
    media_url: serverOwnsMedia ? '' : media_url,
    source_type: serverOwnsMedia ? 'upload' : source_type,
    source_url: serverOwnsMedia ? '' : source_url,
  })
  if (!mediaCheck.ok) {
    return NextResponse.json({ error: 'invalid_media', field: mediaCheck.field, message: serverMessage('review.invalidMedia', requestLocale(req)) }, { status: 400 })
  }
  // A YouTube link whose owner forbids playing it outside YouTube would show "video unavailable" in every feed (web, iPhone and Android all pass through here).
  // Refused only when YouTube explicitly says so; a network error or timeout never blocks a post.
  if (!serverOwnsMedia && source_type === 'youtube' && source_url && !(await isYouTubeEmbeddable(source_url))) {
    return NextResponse.json({ error: 'video_not_embeddable', message: serverMessage('links.notEmbeddable', requestLocale(req)) }, { status: 400 })
  }
  if (parsedVideo.id && videoDeps) {
    const inspected = await inspectVideoForPost({ assetId: parsedVideo.id, ownerId: user.id }, videoDeps)
    if (!inspected.ok) return videoFailureResponse(inspected, requestLocale(req))
    if (inspected.reused) return NextResponse.json({ ok: true, reused: true, review_id: inspected.reviewId })
    videoPost = { assetId: parsedVideo.id, resumeReviewId: inspected.reviewId }
  }

  // Check if user has a past booking here → verified badge
  const today = new Date().toISOString().slice(0, 10)
  const { data: booking } = await supabase
    .from('bookings')
    .select('id')
    .eq('user_id', user.id)
    .eq('place_id', placeId)
    .lt('date', today)
    .limit(1)
    .maybeSingle()

  const isVerified = !!booking

  // Check duplicate (1 review per user per place)
  const { data: existing } = await supabase
    .from('reviews')
    .select('id')
    .eq('user_id', user.id)
    .eq('place_id', placeId)
    .maybeSingle()

  if (existing) {
    return NextResponse.json({ error: 'already_reviewed', message: serverMessage('review.alreadyReviewed', requestLocale(req)) }, { status: 409 })
  }

  // Explore video: claim the video for this post (promote the HLS copy, ready -> published, post id stamped atomically). From here on a retry resumes the SAME post.
  let videoReviewId: string | null = null
  if (videoPost && videoDeps) {
    const claimed = await claimVideoForPost({ assetId: videoPost.assetId, ownerId: user.id, resumeReviewId: videoPost.resumeReviewId }, videoDeps)
    if (!claimed.ok) return videoFailureResponse(claimed, requestLocale(req))
    if (claimed.reused) return NextResponse.json({ ok: true, reused: true, review_id: claimed.reviewId })
    videoReviewId = claimed.reviewId
    // The server's facts replace whatever the client sent about the media: the playable URL, the type, the real length.
    media_url = claimed.manifestUrl
    content_type = 'video'
    source_type = 'upload'
    source_url = ''
    videoDuration = claimed.durationSec ?? 0
  }

  // Music reuse is retired: a clip's audio is no longer auto-registered as a
  // reusable "original sound" (that only existed so others could "use this
  // sound", which is gone). A clip plays its OWN embedded audio unless the poster
  // picked a LIBRARY soundtrack above, in which case `reviewData.music` records
  // that choice by reference (never a copy of the audio).

  const reviewData: Record<string, unknown> = {
    user_id: user.id,
    place_id: placeId,
    place_name: placeName,
    place_address: placeAddress,
    body: body || '',
    is_verified: isVerified,
  }
  if (rating > 0) reviewData.rating = rating
  if (photos.length > 0) reviewData.photos = photos
  if (content_type && content_type !== 'photo') reviewData.content_type = content_type
  if (media_url) reviewData.media_url = media_url
  if (thumbnail) reviewData.thumbnail = thumbnail
  if (source_type && source_type !== 'upload') reviewData.source_type = source_type
  if (source_url) reviewData.source_url = source_url
  if (hashtags.length > 0) reviewData.hashtags = hashtags
  if (music) reviewData.music = music
  // Explore video: the post id was fixed at the claim, so a retry after a crash writes the same post.
  if (videoReviewId) reviewData.id = videoReviewId

  // ── Content safety publication gate ────────────────────────────────────────
  // The actual publication boundary. New content receives its lifecycle state
  // HERE, before it is stored, so nothing becomes public without a decision.
  //
  // While the gate is inactive this adds no columns at all, and the post is
  // stored exactly as it always was. When it is active, an evaluation that fails
  // yields UNDER_REVIEW — held, never restricted, and never an accusation.
  const isLinkPost = typeof reviewData.source_type === 'string' && reviewData.source_type !== 'upload' && !!reviewData.source_url
  const textOnlyGate = !!videoReviewId || isLinkPost
  const { columns: lifecycle } = await decidePublication(
    {
      id: 'pending',
      body: reviewData.body,
      hashtags: reviewData.hashtags,
      place_name: reviewData.place_name,
      place_address: reviewData.place_address,
      // A clip that came through the Explore pipeline was ALREADY examined there (frames, speech and on-screen text) and is only here because it
      // was approved (inspectVideoForPost refuses anything else). This older engine cannot examine a video at all (examination INCOMPLETE ->
      // LEGAL_REVIEW_REQUIRED -> RESTRICTED), which held every approved clip back: the first real clip (26/11/2026) was approved in 70 s and
      // then parked. So for such a post it judges the TEXT (caption, hashtags, place) only; the media was judged by the pipeline.
      // A link post (YouTube etc.) is the same case, by Owner decision 14/12/2026: the video lives on the other platform and is moderated there, and this
      // engine cannot examine it, so every such post was parked for good (nothing ever re-reviews it). It judges the TEXT only.
      content_type: textOnlyGate ? undefined : reviewData.content_type,
      source_type: textOnlyGate ? undefined : reviewData.source_type,
      media_url: textOnlyGate ? undefined : reviewData.media_url,
      thumbnail: textOnlyGate ? undefined : reviewData.thumbnail,
    },
    new Date().toISOString(),
  )
  Object.assign(reviewData, lifecycle)

  // ── The write goes through the SERVICE ROLE, never the caller's client ─────
  //
  // security-audit H1: `reviews` is closed to direct INSERT from the `authenticated` role
  // (migration 20260928_revoke_reviews_insert.sql) — otherwise anyone could skip this route and
  // POST a row to PostgREST with publication_state 'PUBLISHED', is_verified true and any counters,
  // which is moderation bypassed by construction. So this route is the only writer, and every
  // column it writes is decided HERE: user_id from the verified session, is_verified from the
  // booking lookup, the lifecycle columns from decidePublication, the rest from the parsed and
  // validated body fields above (the body is never spread into the row).
  //
  // Everything RLS used to enforce on this insert is enforced before this line: sign-in (401),
  // anonymous sessions refused, account restrictions, the 18+ gate, the daily cap, validation,
  // and the one-review-per-place check.
  const writer = createAdminClient()
  let { data: insData, error: insertError } = await writer.from('reviews').insert(reviewData).select('id').maybeSingle()

  // If photos column doesn't exist yet, retry without it
  if (insertError && photos.length > 0 && insertError.message?.includes('photos')) {
    console.warn('photos column missing, retrying without photos:', insertError.message)
    const { error: retryError } = await writer.from('reviews').insert({ ...reviewData, photos: undefined })
    insertError = retryError ?? null
  }

  // If rating check constraint fails, retry with rating omitted
  if (insertError && rating > 0 && (insertError.message?.includes('rating') || insertError.code === '23514')) {
    console.warn('rating constraint, retrying without rating:', insertError.message)
    const dataNoRating = { ...reviewData }
    delete dataNoRating.rating
    const { error: retryError2 } = await writer.from('reviews').insert(dataNoRating)
    insertError = retryError2 ?? null
  }

  // Explore video: the same post id written twice (two retries racing) is the post already being there, not a failure.
  if (insertError && videoReviewId && insertError.code === '23505') {
    const { data: already } = await writer.from('reviews').select('id').eq('id', videoReviewId).maybeSingle()
    if (already) insertError = null
  }

  if (insertError) {
    // Log concise detail server-side for debugging; never leak DB error text to the client.
    console.error('Review insert error:', insertError.code ?? insertError.message)
    return NextResponse.json({ error: 'save_failed', message: serverMessage('review.saveFailed', requestLocale(req)) }, { status: 500 })
  }

  rebuildProfile(user.id, supabase).catch(() => {})

  // People who follow the author hear about a post that is PUBLIC now (gate off = no state column = public). A held post notifies nobody.
  const publishedId = videoReviewId ?? (insData as { id?: string } | null)?.id
  const state = (lifecycle as { publication_state?: string }).publication_state
  if (publishedId && (!state || state === 'PUBLISHED')) {
    await notifyFollowersOfPost({
      admin: writer,
      authorId: user.id,
      reviewId: publishedId,
      contentType: reviewData.content_type as string | undefined,
      body: reviewData.body as string | undefined,
      placeName: reviewData.place_name as string | undefined,
    })
  }

  // Tell the author what happened to their own post.
  //
  // Without this the gate is silent: the upload returns ok:true, the post is
  // held, and it never appears — which reads as the product losing the post.
  // `authorModerationPayload` returns null while the gate is inactive, so the
  // response shape is unchanged for anyone who has not turned the gate on.
  const lang =
    searchParam(req, 'lang') ||
    req.headers.get('accept-language')?.split(',')[0]?.trim() ||
    'vi'
  const moderation = authorModerationPayload(lifecycle, lang.toLowerCase().startsWith('en') ? 'en' : 'vi')

  return NextResponse.json({ ok: true, is_verified: isVerified, ...(videoReviewId ? { review_id: videoReviewId } : {}), ...(moderation ? { moderation } : {}) })
}

/** Explore video: the answer for a video that cannot be posted (not yours, not ready, not deliverable right now). Codes the apps can act on, plus a sentence for people. */
function videoFailureResponse(f: VideoPostFailure, locale: ReturnType<typeof requestLocale>) {
  // One literal code per branch (the API error contract wants literals, not a computed value).
  if (f.error === 'video_not_ready') return NextResponse.json({ error: 'video_not_ready', message: serverMessage('video.notReady', locale) }, { status: f.status })
  if (f.error === 'video_promoting') return NextResponse.json({ error: 'video_promoting', message: serverMessage('video.notReady', locale) }, { status: f.status })
  if (f.error === 'video_in_use') return NextResponse.json({ error: 'video_in_use', message: serverMessage('video.notReady', locale) }, { status: f.status })
  if (f.error === 'video_unavailable') return NextResponse.json({ error: 'video_unavailable', message: serverMessage('video.deliveryUnavailable', locale) }, { status: f.status })
  return NextResponse.json({ error: 'video_not_found', message: serverMessage('video.notAvailable', locale) }, { status: f.status })
}
