import { isSafeHttpsUrl } from '@/lib/security/urlGuard'
import { isTrustedMediaUrl } from '@/lib/media/trustedHosts'
import { SUPPORTED_LINK_SOURCES, type LinkSource } from '@/lib/links/platforms'

/** The hosts a provider's links live on. Keyed by LinkSource, so adding a provider without its hosts is a compile error.
 *  (`detectSource` is a substring match and would accept `https://evil.example/?x=youtube.com`; this checks the host.) */
const PROVIDER_HOSTS: Record<LinkSource, RegExp> = {
  youtube: /^(([a-z0-9-]+\.)*youtube\.com|([a-z0-9-]+\.)*youtube-nocookie\.com|([a-z0-9-]+\.)*youtu\.be)$/i,
}

function belongsToProvider(url: string, provider: string): boolean {
  const re = (PROVIDER_HOSTS as Record<string, RegExp | undefined>)[provider]
  if (!re) return false
  try { return re.test(new URL(url).hostname) } catch { return false }
}

// The ONE rule for every URL a review / clip post may carry (security audit 2/12/2026). A post used to store `source_url`,
// `source_type`, `media_url`, `thumbnail` and `photos` exactly as the client sent them: `javascript:` in the "Watch" link,
// or an image on any host, reached every viewer. A URL is accepted only as an https address of a public host, or as one of
// our own static placeholder posters; the source type is "upload" or a provider the product supports, and a link post's
// URL must really belong to that provider. Pure.

export interface PostMediaFields {
  photos: readonly string[]
  media_url: string
  thumbnail: string
  source_type: string
  source_url: string
}

export type PostMediaCheck = { ok: true } | { ok: false; field: 'photos' | 'media_url' | 'thumbnail' | 'source_type' | 'source_url' }

/** Our own static posters (served from /public): the only relative path a post may carry. */
const OWN_PLACEHOLDER = /^\/placeholders\/[a-z0-9._-]+$/i

function acceptableUrl(value: string): boolean {
  if (value === '') return true
  if (value !== value.trim()) return false
  return OWN_PLACEHOLDER.test(value) || isSafeHttpsUrl(value)
}

/**
 * What a post may DISPLAY (photos, media_url, thumbnail) is narrower than any safe https URL: our own storage (Cloud Storage bucket, Vercel Blob), our video CDN host,
 * a YouTube poster or watch address, or a placeholder. An image on someone else's host would let the author see every viewer's IP and browser (a tracking pixel) and swap the picture later.
 * Measured on production 2/12/2026 before this was turned on: every existing post uses storage.googleapis.com/<bucket> or the video CDN host.
 */
export function ownedMediaUrl(value: string, env: NodeJS.ProcessEnv = process.env): boolean {
  if (value === '') return true
  if (value !== value.trim()) return false
  if (OWN_PLACEHOLDER.test(value)) return true
  if (!isSafeHttpsUrl(value)) return false
  if (isTrustedMediaUrl(value, env)) return true
  let host: string
  try { host = new URL(value).hostname.toLowerCase() } catch { return false }
  const cdn = env.VIDEO_CDN_HOST?.trim().toLowerCase()
  if (cdn && host === cdn) return true
  if (host === 'i.ytimg.com' || host === 'img.youtube.com') return true
  return (SUPPORTED_LINK_SOURCES as readonly string[]).some(p => belongsToProvider(value, p))
}

export function checkPostMediaFields(f: PostMediaFields, env: NodeJS.ProcessEnv = process.env): PostMediaCheck {
  if (!f.photos.every(p => ownedMediaUrl(p, env))) return { ok: false, field: 'photos' }
  if (!ownedMediaUrl(f.media_url, env)) return { ok: false, field: 'media_url' }
  if (!ownedMediaUrl(f.thumbnail, env)) return { ok: false, field: 'thumbnail' }
  if (!acceptableUrl(f.source_url) || OWN_PLACEHOLDER.test(f.source_url)) return { ok: false, field: 'source_url' }

  if (f.source_type !== 'upload') {
    if (!(SUPPORTED_LINK_SOURCES as readonly string[]).includes(f.source_type)) return { ok: false, field: 'source_type' }
    if (f.source_url === '' || !belongsToProvider(f.source_url, f.source_type)) return { ok: false, field: 'source_url' }
  }
  return { ok: true }
}
