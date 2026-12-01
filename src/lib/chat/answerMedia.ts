// The pictures INSIDE an answer, kept with the saved conversation (owner 1/12/2026: "ko lưu ảnh thì user mở lại đâu có thấy hình ảnh trong khung chat nữa").
//
// They reach the client as live ANNOTATIONS of the assistant message (tappy.doc_media.v1: item pictures; tappy.subject_images.v1: subject cards, gallery, itinerary stops) and used to be dropped when
// the conversation was saved. A saved assistant message now carries `media`: those SAME annotations, re-validated, as REFERENCES: https picture URLs plus the names they belong to. NEVER bytes: no
// third-party picture is copied into our storage. A third-party URL may stop working, which every renderer already tolerates (onError hides the picture).
//
// NOT included, on purpose: the PLACE CARDS (tappy.places.v1). That annotation is deliberately never stored (Google Places storage terms; see EMIT_PLACES_ANNOTATION in lib/config/product.ts); a
// reopened conversation shows the answer without the venue cards, as before.
//
// Budget: the conversation row is capped (512 KB, /api/conversations). Media must never be the reason a save is refused, so it has its own total cap and is dropped oldest-first, and it gets
// nothing at all when the text alone is already close to the row cap. Pure, no I/O; used by the browser before saving AND by the route (a client is never trusted).
import { sanitizeDocMedia, type DocMediaAnnotation } from '@/lib/answerDoc/media'
import { sanitizeSubjectImages, type SubjectImagesAnnotation } from '@/lib/answerDoc/subjectImages'

export type AnswerMediaAnnotation = DocMediaAnnotation | SubjectImagesAnnotation

/** The conversation row cap enforced by /api/conversations (POST and PUT). */
export const CONVERSATION_PAYLOAD_BYTES = 512 * 1024
/** One message never carries more than this much media. */
export const ANSWER_MEDIA_MAX_MESSAGE_BYTES = 24 * 1024
/** All the media of one conversation never takes more than this. */
export const ANSWER_MEDIA_MAX_TOTAL_BYTES = 160 * 1024
/** Room left for everything else in the row when media is added. */
const ROW_HEADROOM_BYTES = 4096

const isRecord = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v)
const size = (v: unknown) => JSON.stringify(v).length

/**
 * The picture annotations among `raw` (a message's annotations, or an already saved `media` list): re-validated by the live readers' own sanitizers, at most one per kind (the last valid one wins),
 * in the order doc media then subject images, and at most 24 KB in all (an annotation that does not fit is left out whole). Anything else in the list (place cards, status…) is ignored.
 */
export function sanitizeAnswerMedia(raw: unknown): AnswerMediaAnnotation[] {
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
  return out
}

/**
 * The same messages with `media` kept only where it fits: the text alone is measured first, media may use what is left of the row (minus a headroom) up to 160 KB in all, newest messages first.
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
