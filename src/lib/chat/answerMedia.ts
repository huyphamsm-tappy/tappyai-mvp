// The pictures INSIDE an answer, kept with the saved conversation (owner 1/12/2026: "ko lưu ảnh thì user mở lại đâu có thấy hình ảnh trong khung chat nữa").
//
// They reach the client as live ANNOTATIONS of the assistant message (tappy.doc_media.v1: item pictures; tappy.subject_images.v1: subject cards, gallery, itinerary stops) and used to be dropped when
// the conversation was saved. A saved assistant message now carries `media`: those SAME annotations, re-validated, as REFERENCES: https picture URLs plus the names they belong to. NEVER bytes: no
// third-party picture is copied into our storage. A third-party URL may stop working, which every renderer already tolerates (onError hides the picture).
//
// ALSO saved (OWNER DECISION 1/12/2026, Huy): the venue PLACE CARDS (tappy.places.v1), exactly the view the live renderer reads (readPlacesLiveView), so a reopened conversation shows the same cards
// without searching again. The owner accepts the Serper / Google data-terms risk and handles it himself. It is ONE switch: persistPlacesAnnotation() (env PERSIST_PLACES_ANNOTATION, default ON,
// lib/config/product.ts). A card set the server WITHHELD (a `cleared` frame, e.g. a named-venue lookup) or a preliminary set is never saved: the live reader already resolves both to "no final view".
//
// Budget: the conversation row is capped (512 KB, /api/conversations). Media must never be the reason a save is refused, so it has its own caps (per message and in total), is dropped oldest-first, and
// it gets nothing at all when the text alone is already close to the row cap. Pure, no I/O; used by the browser before saving AND by the route (a client is never trusted).
import { sanitizeDocMedia, type DocMediaAnnotation } from '@/lib/answerDoc/media'
import { sanitizeSubjectImages, type SubjectImagesAnnotation } from '@/lib/answerDoc/subjectImages'
import { PLACES_ANNOTATION_KIND, readPlacesLiveView, isUsableActionUrl, isHttpUrl, type PlacesLiveView, type LivePlace } from '@/lib/recommendation/liveView'
import { isSafeHttpsUrl } from '@/lib/security/urlGuard'
import { persistPlacesAnnotation } from '@/lib/config/product'
import { readPresentationFrame } from '@/lib/presentation/read'
import { presentationAnnotation } from '@/lib/presentation/declare'

export type PresentationAnnotation = ReturnType<typeof presentationAnnotation>
export type AnswerMediaAnnotation = DocMediaAnnotation | SubjectImagesAnnotation | PlacesLiveView | PresentationAnnotation

/** The declared blocks (tappy.presentation.v1) of one message never take more than this. */
export const PRESENTATION_MAX_MESSAGE_BYTES = 32 * 1024

/** The conversation row cap enforced by /api/conversations (POST and PUT). */
export const CONVERSATION_PAYLOAD_BYTES = 512 * 1024
/** The PICTURE annotations (item / subject pictures) of one message never take more than this. */
export const ANSWER_MEDIA_MAX_MESSAGE_BYTES = 24 * 1024
/** The place cards of one message never take more than this (a real 8-card set is about 8 KB; see answerMediaPlaces.test). */
export const PLACES_MAX_MESSAGE_BYTES = 32 * 1024
/** All the media of one conversation never takes more than this. */
export const ANSWER_MEDIA_MAX_TOTAL_BYTES = 256 * 1024
/** Room left for everything else in the row when media is added. */
const ROW_HEADROOM_BYTES = 4096
const MAX_PLACE_ACTIONS = 6

const isRecord = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v)
const size = (v: unknown) => JSON.stringify(v).length

/** The fields of a card the renderer reads (LivePlace). Anything else on an item is dropped. */
const PLACE_KEYS = ['id', 'domain', 'kind', 'name', 'image', 'address', 'rating', 'ratingCount', 'stars', 'tappyRating', 'openingHours', 'openNow', 'phone', 'priceLevel', 'priceSignal', 'priceRangeText', 'stayOffer', 'openingHoursWeek', 'distanceKm', 'categories', 'flags', 'rank', 'shortlistPosition', 'recommended', 'matchVerdict', 'reasons', 'tradeOff', 'actions'] as const

function hardenPlace(item: LivePlace): LivePlace {
  const o = item as unknown as Record<string, unknown>
  const out: Record<string, unknown> = {}
  for (const k of PLACE_KEYS) if (o[k] !== undefined) out[k] = o[k]
  if (typeof out.image === 'string' && (out.image.length > 2048 || !isSafeHttpsUrl(out.image))) delete out.image
  const stay = out.stayOffer
  if (isRecord(stay) && 'url' in stay && !(isHttpUrl(stay.url) && stay.url.length <= 2048)) delete out.stayOffer
  out.actions = (Array.isArray(o.actions) ? o.actions : [])
    .filter((a): a is Record<string, unknown> => isRecord(a) && typeof a.kind === 'string' && isUsableActionUrl(a.kind as never, a.url) && (a.url as string).length <= 2048)
    .slice(0, MAX_PLACE_ACTIONS)
  return out as unknown as LivePlace
}

/**
 * The FINAL place view of a message's annotations (the same reader the live card uses, so a `cleared` frame or a preliminary-only set gives nothing), hardened for storage: only the keys the card
 * renders, https pictures, http(s) links and `tel:` calls only, at most 6 actions per card; and held to PLACES_MAX_MESSAGE_BYTES by dropping the LAST cards (the ones behind "Xem thêm") until it fits.
 */
function storablePlacesView(raw: unknown): PlacesLiveView | null {
  // only version 1 frames (the live reader checks the kind, not the version)
  const frames = Array.isArray(raw) ? raw.filter(a => !isRecord(a) || a.kind !== PLACES_ANNOTATION_KIND || a.v === 1) : null
  const live = readPlacesLiveView(frames)
  if (!live || live.preliminary) return null
  let items = live.items.map(hardenPlace)
  const build = (list: LivePlace[]): PlacesLiveView => {
    const ids = new Set(list.map(i => i.id))
    const { items: _items, picked, shown, ...rest } = live
    return {
      ...rest,
      items: list,
      ...(picked ? { picked: picked.filter(id => ids.has(id)) } : {}),
      ...(typeof shown === 'number' ? { shown: Math.min(shown, list.length) } : {}),
    } as PlacesLiveView
  }
  let view = build(items)
  while (items.length > 1 && size(view) > PLACES_MAX_MESSAGE_BYTES) { items = items.slice(0, -1); view = build(items) }
  if (items.length === 0 || size(view) > PLACES_MAX_MESSAGE_BYTES) return null
  return view
}

/**
 * The picture annotations among `raw` (a message's annotations, or an already saved `media` list): re-validated by the live readers' own sanitizers, at most one per kind (the last valid one wins),
 * in the order doc media then subject images, and at most 24 KB in all (an annotation that does not fit is left out whole). Anything else in the list (place cards, status…) is ignored.
 */
export function sanitizeAnswerMedia(raw: unknown, opts: { places?: boolean } = {}): AnswerMediaAnnotation[] {
  if (!Array.isArray(raw)) return []
  let doc: DocMediaAnnotation | null = null
  let subject: SubjectImagesAnnotation | null = null
  for (const a of raw) {
    const d = sanitizeDocMedia(a)
    if (d) { doc = d; continue }
    const s = sanitizeSubjectImages(a)
    if (s) subject = s
  }
  const out: AnswerMediaAnnotation[] = []
  let used = 2
  for (const a of [doc, subject]) {
    if (!a) continue
    const n = size(a) + 1
    if (used + n > ANSWER_MEDIA_MAX_MESSAGE_BYTES) continue
    used += n
    out.push(a)
  }
  // the place cards: the one switch (owner decision 1/12/2026); the pictures above are never affected by it
  if (opts.places ?? persistPlacesAnnotation()) {
    const places = storablePlacesView(raw)
    if (places) out.push(places)
  }
  // 3/12/2026 (owner: pictures, cards and "Đặt qua đối tác" vanished when a conversation was reopened): the blocks the model declared (subject cards, comparison, questions, booking) were only kept
  // in a tab's memory. They are now saved too, as the SAME frame the live renderers read, re-validated by that reader (contract + https booking links), and held to their own cap.
  const presentation = storablePresentation(raw)
  if (presentation) out.push(presentation)
  return out
}

/** The message's presentation frame, re-read by the live reader (so nothing it would not draw is saved) and rebuilt in its canonical shape; null when empty or over the cap. */
function storablePresentation(raw: unknown): PresentationAnnotation | null {
  const frame = readPresentationFrame(raw)
  if (!frame) return null
  const a = presentationAnnotation(frame.presentation, frame.links)
  return size(a) <= PRESENTATION_MAX_MESSAGE_BYTES ? a : null
}

/**
 * Rows as they are READ: with the place switch off (PERSIST_PLACES_ANNOTATION=false) a place card that was stored earlier is not returned either, so one switch stops both writing and showing it. With
 * the switch on (the default) the rows come back untouched. Never mutates its input.
 */
export function stripStoredPlaces<R extends { messages?: unknown }>(rows: R[], enabled: boolean = persistPlacesAnnotation()): R[] {
  if (enabled) return rows
  return rows.map(r => {
    if (!Array.isArray(r.messages)) return r
    return {
      ...r,
      messages: r.messages.map(m => {
        if (!isRecord(m) || !Array.isArray(m.media)) return m
        const kept = m.media.filter(a => !(isRecord(a) && a.kind === PLACES_ANNOTATION_KIND))
        if (kept.length === m.media.length) return m
        const { media: _media, ...rest } = m
        return kept.length ? { ...rest, media: kept } : rest
      }),
    }
  })
}

/**
 * The same messages with `media` kept only where it fits: the text alone is measured first, media may use what is left of the row (minus a headroom) up to 256 KB in all, newest messages first.
 * A message whose media does not fit loses ONLY its media. Never mutates its input; a value that is not a list passes through.
 */
export function applyMediaBudget<T>(messages: T[]): T[] {
  if (!Array.isArray(messages)) return messages
  const textOnly = messages.map(m => { if (!isRecord(m) || !('media' in m)) return m; const { media: _media, ...rest } = m; return rest })
  const room = Math.max(0, Math.min(ANSWER_MEDIA_MAX_TOTAL_BYTES, CONVERSATION_PAYLOAD_BYTES - size(textOnly) - ROW_HEADROOM_BYTES))
  let used = 0
  const keep = new Set<number>()
  for (let i = messages.length - 1; i >= 0; i--) {
    const m = messages[i]
    if (!isRecord(m) || !Array.isArray(m.media) || m.media.length === 0) continue
    const n = size(m.media) + 9
    if (used + n > room) continue
    used += n
    keep.add(i)
  }
  return messages.map((m, i) => {
    if (!isRecord(m) || !('media' in m)) return m
    return keep.has(i) ? m : textOnly[i] as T
  })
}
