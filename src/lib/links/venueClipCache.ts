import { createHash } from 'node:crypto'
import { isDistributedStoreConfigured, namespacedKey } from '@/lib/security/distributedRateLimit'
import { kvCommand } from '@/lib/ai/tools/serperCache'

// ── VERIFIED REVIEW CLIP PER VENUE, KEPT 30 DAYS (owner 07/12/2026) ─────────────
//
// The review clip of one venue is found by a search of its own (one credit) and then checked against the venue's name and address.
// That result does not change from one user to the next, so it is kept in the shared store and every later turn that shows the same
// venue reads it instead of paying again:
//
//   found      → the clip link, 30 days (a clip can be deleted; after 30 days it is looked for again)
//   not found  → a short "nothing verified" note, 3 days (so a venue with no clip is not searched on every turn)
//
// Only a LINK is stored (a public tiktok.com / youtube.com address already validated by the caller), never page text.
// The key is a hash of the venue name + address, namespaced per environment like every other shared key. Fails OPEN: no store, a timeout
// or a malformed value reads as "unknown" and writes nothing — it costs a credit, never an answer.

export type ClipPlatform = 'tiktok' | 'youtube'

export const CLIP_FOUND_TTL_SECONDS = 30 * 86_400
export const CLIP_MISS_TTL_SECONDS = 3 * 86_400

/** `undefined` = nothing stored (search); `null` = searched recently and found nothing verified; string = the verified link. */
export type ClipLookup = string | null | undefined

export interface ClipCache {
  get(platform: ClipPlatform, name: string, address: string | null | undefined): Promise<ClipLookup>
  set(platform: ClipPlatform, name: string, address: string | null | undefined, url: string | null): Promise<void>
}

function norm(s: string | null | undefined): string {
  return (s ?? '').normalize('NFC').toLowerCase().replace(/\s+/g, ' ').trim()
}

export function clipCacheKey(platform: ClipPlatform, name: string, address: string | null | undefined, env: NodeJS.ProcessEnv = process.env): string {
  const h = createHash('sha256').update(`${norm(name)}|${norm(address)}`).digest('hex')
  // v4 (07/12): the page-text rule now also refuses "home city + another city" and YouTube pages are really read, so older entries are dropped.
  // Bump this whenever the rule that decides "this clip is about this venue" changes.
  return namespacedKey(`venueclip:v4:${platform}:${h}`, env)
}

export function sharedClipCache(env: NodeJS.ProcessEnv = process.env): ClipCache {
  return {
    async get(platform, name, address) {
      if (!norm(name) || !isDistributedStoreConfigured(env)) return undefined
      try {
        const raw = await kvCommand(['GET', clipCacheKey(platform, name, address, env)], env)
        if (typeof raw !== 'string' || !raw) return undefined
        const v = JSON.parse(raw) as { v?: unknown; url?: unknown } | null
        if (!v || v.v !== 1) return undefined
        if (v.url === null) return null
        return typeof v.url === 'string' && /^https:\/\//.test(v.url) ? v.url : undefined
      } catch {
        return undefined
      }
    },
    async set(platform, name, address, url) {
      if (!norm(name) || !isDistributedStoreConfigured(env)) return
      if (url !== null && !/^https:\/\//.test(url)) return
      try {
        const json = JSON.stringify({ v: 1, at: new Date().toISOString(), url })
        await kvCommand(['SET', clipCacheKey(platform, name, address, env), json, 'EX', String(url ? CLIP_FOUND_TTL_SECONDS : CLIP_MISS_TTL_SECONDS)], env)
      } catch {
        /* fail open */
      }
    },
  }
}
