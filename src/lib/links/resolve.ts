// SERVER-ONLY link resolver. The backend owns all URL resolution: source
// detection, metadata, thumbnail resolution and fallback. The frontend calls
// POST /api/links/resolve and stores whatever this returns verbatim.
//
// V1 supports YouTube only (product decision 2026-07-26). Any other URL resolves
// to null → the route returns 400 and the composer refuses the post.
//
// SSRF note: we never fetch the user's URL directly. The only outbound fetch is
// to the hardcoded, trusted YouTube oEmbed endpoint, with the user URL passed
// only as a query VALUE.

import {
  detectSource,
  extractYouTubeId,
  youTubeThumbnail,
  type LinkSource,
} from './platforms'

export interface ResolvedLink {
  source_type: LinkSource
  source_url: string
  /** GUARANTEED non-empty — real thumbnail, or a platform placeholder path. */
  thumbnail: string
  title: string
  author: string
  /** False only when YouTube itself says the owner forbids playing the video outside YouTube (oEmbed answers 401/403). */
  embeddable: boolean
}

const FETCH_TIMEOUT_MS = 5000
const UA = 'Mozilla/5.0 (compatible; TappyAI/1.0)'

/**
 * YouTube's oEmbed answers 401 (or 403) for a video whose owner turned off "allow embedding": the in-app player then shows
 * "Video unavailable - the owner disabled playback on other sites". Anything else (a network error, a timeout, a 5xx, a 404) is
 * NOT proof, so a post is never refused for it: `embeddable` is false only on that explicit answer.
 */
async function youtubeMeta(url: string): Promise<{ title: string; author: string; embeddable: boolean }> {
  try {
    const res = await fetch(
      `https://www.youtube.com/oembed?url=${encodeURIComponent(url)}&format=json`,
      { headers: { 'User-Agent': UA }, signal: AbortSignal.timeout(FETCH_TIMEOUT_MS) }
    )
    if (res.status === 401 || res.status === 403) return { title: '', author: '', embeddable: false }
    if (!res.ok) return { title: '', author: '', embeddable: true }
    const d = await res.json()
    return { title: typeof d.title === 'string' ? d.title : '', author: typeof d.author_name === 'string' ? d.author_name : '', embeddable: true }
  } catch {
    return { title: '', author: '', embeddable: true }
  }
}

/** True unless YouTube explicitly says this video cannot be played outside YouTube (see `youtubeMeta`). */
export async function isYouTubeEmbeddable(url: string): Promise<boolean> {
  return (await youtubeMeta(url)).embeddable
}

/**
 * Resolve a pasted URL into a clean, storable descriptor. Returns null for an
 * unsupported/unparseable source (caller surfaces a 400). `thumbnail` is never
 * empty on a non-null result.
 */
export async function resolveLink(rawUrl: string): Promise<ResolvedLink | null> {
  const source_url = rawUrl.trim()
  const source = detectSource(source_url)
  if (!source) return null // unsupported provider (TikTok/FB/IG/other) → 400

  if (source === 'youtube') {
    const id = extractYouTubeId(source_url)
    if (!id) return null // recognizably YouTube but no parseable id → not storable
    const canonical = `https://www.youtube.com/watch?v=${id}` // one stored shape; also what oEmbed answers best
    const { title, author, embeddable } = await youtubeMeta(canonical)
    return { source_type: 'youtube', source_url: canonical, thumbnail: youTubeThumbnail(id), title, author, embeddable }
  }

  return null
}
