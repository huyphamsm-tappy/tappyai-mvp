// Pictures of the web chat, kept with the saved conversation (owner 30/11/2026; server side: lib/chat/aiMedia.ts, POST /api/chat-media, /api/conversations).
//
// SAVING. When a reply finishes the browser holds each picture the person sent as a data URL inside the message's `experimental_attachments`. Before the conversation is saved, every
// such picture of a USER message is uploaded once and the saved message carries a REFERENCE instead ({ path, contentType, name, width, height }); `known` remembers the references by
// message id, so the next save of the same conversation uploads nothing again. A picture that cannot be uploaded is left out of the saved message (the text is saved exactly as before) and
// is tried again on the next save.
// REOPENING. The server returns each reference with a fresh short-lived `url`; `restoredAttachments` turns those into the chat's own attachments (the same shape a live message has), and
// remembers every reference (even one whose link is missing) so a later save does not lose it.
// Pure: the upload and the data-URL reading are injected.

import { sanitizeAnswerMedia, applyMediaBudget, type AnswerMediaAnnotation } from './answerMedia'

export interface SavedRef { path: string; contentType: string; name?: string; width?: number; height?: number }

export interface AttachmentDeps {
  /** Uploads one picture; the reference, or null when the server refused it. */
  upload: (blob: Blob, name: string) => Promise<SavedRef | null>
  /** Reads a data URL into a Blob. */
  toBlob: (dataUrl: string) => Promise<Blob>
}

interface LiveMessage {
  id: string
  role: string
  content: string
  experimental_attachments?: Array<{ url?: string; name?: string; contentType?: string }>
  /** the live annotations of an assistant message (item pictures, subject pictures, place card, status…) */
  annotations?: unknown[]
}

const IMAGE = /^image\/(jpeg|png|webp)$/

/**
 * The messages to save: { role, content } plus `attachments` (references) on a user message that has pictures, and `media` (the picture ANNOTATIONS of the answer, as references; lib/chat/answerMedia.ts)
 * on an assistant message that has them. `knownMedia` remembers the media by message id so that, once the live annotations are gone (the save navigation remounts the chat), the next save still sends it:
 * a save replaces the whole row.
 */
export async function withSavedAttachments(
  messages: readonly LiveMessage[],
  known: Map<string, SavedRef[]>,
  deps: AttachmentDeps,
  knownMedia?: Map<string, AnswerMediaAnnotation[]>,
): Promise<Array<{ role: string; content: string; attachments?: SavedRef[]; media?: AnswerMediaAnnotation[] }>> {
  const out: Array<{ role: string; content: string; attachments?: SavedRef[]; media?: AnswerMediaAnnotation[] }> = []
  for (const m of messages) {
    const base = { role: m.role, content: m.content }
    if (m.role === 'assistant') {
      const fresh = sanitizeAnswerMedia(m.annotations)
      if (fresh.length) knownMedia?.set(m.id, fresh)
      const media = fresh.length ? fresh : knownMedia?.get(m.id)
      out.push(media?.length ? { ...base, media } : base)
      continue
    }
    if (m.role !== 'user') { out.push(base); continue }
    const have = known.get(m.id)
    if (have) { out.push(have.length ? { ...base, attachments: have } : base); continue }
    const pics = (m.experimental_attachments ?? []).filter(a => typeof a.url === 'string' && a.url.startsWith('data:') && IMAGE.test(a.contentType ?? ''))
    if (pics.length === 0) { out.push(base); continue }
    const refs: SavedRef[] = []
    let allDone = true
    for (const a of pics) {
      try {
        const ref = await deps.upload(await deps.toBlob(a.url!), a.name ?? 'image')
        if (ref) refs.push(ref); else allDone = false
      } catch { allDone = false }
    }
    if (allDone) known.set(m.id, refs)
    out.push(refs.length ? { ...base, attachments: refs } : base)
  }
  // the pictures of the answers never make the row too big to save: oldest dropped first (the server applies the same budget)
  return applyMediaBudget(out)
}

/**
 * Saved messages (with the server's fresh `url` on each reference) -> the chat's initial messages, the references by message id, and the answers' picture `media` by message id.
 * `media` comes back as the message's live `annotations` (re-validated: a saved row is data, not trusted), which is exactly what the renderers of the item, subject, gallery and stop pictures read.
 */
export function restoredAttachments(saved: ReadonlyArray<{ role: string; content: string; attachments?: Array<SavedRef & { url?: string }>; media?: unknown }>): {
  messages: Array<{ id: string; role: 'user' | 'assistant'; content: string; experimental_attachments?: Array<{ url: string; name?: string; contentType: string }>; annotations?: AnswerMediaAnnotation[] }>
  known: Map<string, SavedRef[]>
  knownMedia: Map<string, AnswerMediaAnnotation[]>
} {
  const known = new Map<string, SavedRef[]>()
  const knownMedia = new Map<string, AnswerMediaAnnotation[]>()
  const messages = saved.map((m, i) => {
    const id = String(i)
    const role = m.role === 'user' ? 'user' as const : 'assistant' as const
    const refs = (m.attachments ?? []).map(({ url: _url, ...ref }) => ref)
    if (refs.length) known.set(id, refs)
    const shown = (m.attachments ?? []).flatMap(a => (a.url ? [{ url: a.url, ...(a.name ? { name: a.name } : {}), contentType: a.contentType }] : []))
    const media = role === 'assistant' ? sanitizeAnswerMedia(m.media) : []
    if (media.length) knownMedia.set(id, media)
    return { id, role, content: m.content, ...(shown.length ? { experimental_attachments: shown } : {}), ...(media.length ? { annotations: media } : {}) }
  })
  return { messages, known, knownMedia }
}
