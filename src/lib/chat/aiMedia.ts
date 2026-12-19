import type { SupabaseClient } from '@supabase/supabase-js'
import { createAdminClient } from '@/lib/supabase/admin'
import { CHAT_MEDIA_BUCKET, signChatMedia } from '@/lib/messaging/media'
import { randomMediaSuffix } from '@/lib/media/key'
import { imageExt, type SniffedImage } from '@/lib/security/imageType'
import { sanitizeAnswerMedia, applyMediaBudget } from '@/lib/chat/answerMedia'

// ── Pictures in a chat WITH TAPPY, kept with the conversation (owner 30/11/2026) ───────────────────────────────────────────────────────────────────────
//
// A saved message used to hold only { role, content, context }: a picture the person sent, or one shown in an answer, was gone when the history was reopened (web and iOS).
// Now the pictures the PERSON sends live in the private `chat-media` bucket (the same bucket and the same rules as Messenger pictures: JPEG/PNG/WebP, 5 MB, EXIF and GPS removed,
// no client key can read or write it) under "ai/<user>/<file>", one folder per person. A saved message carries only a REFERENCE:
//     attachments: [{ path, contentType, name?, width?, height? }]
// never a link: the server makes a short-lived signed link on every read (attachSignedUrls), so a link that expired never loses the picture. A reference is accepted only for the
// caller's OWN folder, so a message cannot point at somebody else's object. The pictures go when the conversation is deleted (route DELETE) and when the account is deleted
// (mediaDeletion.ts, removeAllAiMediaForUser).
// Pure helpers first; the storage calls are at the end and are the only part that touches the bucket.

export const AI_MEDIA_PREFIX = 'ai'
export const AI_MEDIA_MAX_PER_MESSAGE = 4
/** A link lives this long; every read of the history makes new ones. */
export const AI_MEDIA_URL_TTL_SECONDS = 6 * 3600
const KINDS = ['image/jpeg', 'image/png', 'image/webp'] as const
const FILE_NAME = /^[A-Za-z0-9._-]{1,120}$/
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const REMOVE_CHUNK = 100
const LIST_PAGE = 1000
type StorageDb = Pick<SupabaseClient, 'storage'>

export interface SavedAttachment {
  path: string
  contentType: string
  name?: string
  width?: number
  height?: number
  /** Made on every read, never stored. */
  url?: string
}

/** A new object path for this person: unguessable, the extension of the REAL type. */
export function aiMediaPath(userId: string, kind: SniffedImage): string {
  return `${AI_MEDIA_PREFIX}/${userId}/${Date.now()}-${randomMediaSuffix()}.${imageExt(kind)}`
}

/** Is `path` exactly "ai/<caller>/<plain file name>"? Anything else (another folder, a messenger path, "..", a subfolder, a non-string) is not. */
export function isOwnAiMediaPath(path: unknown, userId: string): path is string {
  if (typeof path !== 'string') return false
  const prefix = `${AI_MEDIA_PREFIX}/${userId}/`
  if (!path.startsWith(prefix)) return false
  const file = path.slice(prefix.length)
  return FILE_NAME.test(file) && file !== '.' && file !== '..' && !file.includes('..')
}

const isRecord = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v)
const size = (v: unknown): number | undefined => (typeof v === 'number' && Number.isInteger(v) && v >= 1 && v <= 20000 ? v : undefined)

function cleanAttachment(raw: unknown, userId: string): SavedAttachment | null {
  if (!isRecord(raw)) return null
  if (!isOwnAiMediaPath(raw.path, userId)) return null
  if (typeof raw.contentType !== 'string' || !(KINDS as readonly string[]).includes(raw.contentType)) return null
  const out: SavedAttachment = { path: raw.path, contentType: raw.contentType }
  if (typeof raw.name === 'string' && raw.name.trim()) out.name = raw.name.trim().slice(0, 120)
  const w = size(raw.width), h = size(raw.height)
  if (w) out.width = w
  if (h) out.height = h
  return out
}

/**
 * What a client may store in `conversations.messages`: everything stays as sent, except `attachments`, which is rebuilt from the valid references of the caller's own folder only
 * (a `url`, an extra field, somebody else's path, a non-picture type are dropped), at most four per message; a message left with none has no `attachments` field.
 * `media` (the pictures INSIDE an answer, lib/chat/answerMedia.ts) is kept only on an ASSISTANT message, rebuilt from the valid picture annotations (https URLs checked by the same sanitizers the live
 * renderers use; place cards and anything else dropped), and the total is held to a budget so media can never make the row too big to save. A message left with none has no `media` field.
 * A value that is not a list of objects is returned as it came (the route has its own shape checks).
 */
export function sanitizeSavedMessages(messages: unknown, userId: string): unknown {
  if (!Array.isArray(messages)) return messages
  const cleaned = messages.map((m) => {
    if (!isRecord(m) || (!('attachments' in m) && !('media' in m))) return m
    const { attachments, media, ...rest } = m
    const out: Record<string, unknown> = { ...rest }
    if ('attachments' in m) {
      const clean = Array.isArray(attachments)
        ? attachments.flatMap((a) => { const c = cleanAttachment(a, userId); return c ? [c] : [] }).slice(0, AI_MEDIA_MAX_PER_MESSAGE)
        : []
      if (clean.length) out.attachments = clean
    }
    if ('media' in m && m.role === 'assistant') {
      const clean = sanitizeAnswerMedia(media)
      if (clean.length) out.media = clean
    }
    return out
  })
  return applyMediaBudget(cleaned)
}

/** Every referenced object path of a message list, once. */
export function aiMediaPathsOf(messages: unknown): string[] {
  const out = new Set<string>()
  if (Array.isArray(messages)) {
    for (const m of messages) {
      if (!isRecord(m) || !Array.isArray(m.attachments)) continue
      for (const a of m.attachments) if (isRecord(a) && typeof a.path === 'string') out.add(a.path)
    }
  }
  return [...out]
}

/** The same messages with a fresh signed `url` on each reference whose object exists. Never mutates its input; no storage call when no message has a reference. */
export async function attachSignedUrls<T>(messages: T[], ownerId?: string): Promise<T[]> {
  const paths = signablePaths(aiMediaPathsOf(messages), ownerId)
  if (paths.length === 0) return messages
  return withLinks(messages, await signChatMedia(paths))
}

/**
 * 4/12/2026 (security audit, defence in depth): when the reader is known, only objects inside THEIR OWN folder ("ai/<owner>/...") are signed. The save already refuses any other path, so this only
 * matters if a row was ever written another way (an old bug, a manual edit): such a path then has no link instead of a link to somebody else's picture.
 */
function signablePaths(paths: string[], ownerId: string | undefined): string[] {
  return ownerId ? paths.filter(p => isOwnAiMediaPath(p, ownerId)) : paths
}

/** A list of conversation rows (the history page): ONE signing call for every picture of every row. */
export async function attachSignedUrlsToRows<R extends { messages?: unknown }>(rows: R[], ownerId?: string): Promise<R[]> {
  const paths = signablePaths(rows.flatMap(r => aiMediaPathsOf(r.messages)), ownerId)
  if (paths.length === 0) return rows
  const links = await signChatMedia(paths)
  return rows.map(r => (Array.isArray(r.messages) ? { ...r, messages: withLinks(r.messages, links) } : r))
}

function withLinks<T>(messages: T[], links: Map<string, string>): T[] {
  return messages.map((m) => {
    if (!isRecord(m) || !Array.isArray(m.attachments)) return m
    const attachments = m.attachments.map((a) => {
      if (!isRecord(a) || typeof a.path !== 'string') return a
      const url = links.get(a.path)
      return url ? { ...a, url } : a
    })
    return { ...m, attachments } as T
  })
}

// ── storage (the only part that touches the bucket) ──────────────────────────────────────────────────────────────────────────────────────────────────

/** Removes these objects, but only those inside the caller's own folder. Throws on a storage error (the caller decides whether that blocks). */
export async function removeAiMedia(userId: string, paths: readonly string[], db: StorageDb = createAdminClient()): Promise<number> {
  const own = paths.filter(p => isOwnAiMediaPath(p, userId))
  let removed = 0
  for (let i = 0; i < own.length; i += REMOVE_CHUNK) {
    const { data, error } = await db.storage.from(CHAT_MEDIA_BUCKET).remove(own.slice(i, i + REMOVE_CHUNK))
    if (error) throw new Error('ai media: removal failed')
    removed += data?.length ?? 0
  }
  return removed
}

/** Every AI-chat picture of one person (account deletion). The id goes into a path: anything that is not exactly a uuid is refused. Throws on a storage error. */
export async function removeAllAiMediaForUser(userId: string, db: StorageDb = createAdminClient()): Promise<number> {
  if (!UUID.test(userId)) throw new Error('ai media: not a user id')
  const folder = `${AI_MEDIA_PREFIX}/${userId}`
  let removed = 0
  for (;;) {
    const { data, error } = await db.storage.from(CHAT_MEDIA_BUCKET).list(folder, { limit: LIST_PAGE, offset: 0 })
    if (error) throw new Error('ai media: list failed')
    const names = (data ?? []).flatMap(o => (o.name ? [`${folder}/${o.name}`] : []))
    if (names.length === 0) return removed
    removed += await removeAiMedia(userId, names, db)
    if (names.length < LIST_PAGE) return removed
  }
}
