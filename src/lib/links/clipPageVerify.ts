import { areaPhrasesOf, hasStrongName, isGenericName, textNamesArea, textNamesWholeHeadName } from './placeAttribution'
import { namesOwnCity } from './tiktokAttribution'

// ── THE CLIP'S OWN TEXT, NOT THE SEARCH SNIPPET (owner 07/12) ───────────────────
//
// The search result's title/snippet is a few words. Spot-checking 13 production clips showed what it cannot tell: a chè shop's TikTok
// that is about the SAME NAME in California, a clip about another place that merely sits in the same district. The clip's own page
// carries the description the author wrote (TikTok "desc", YouTube title + description), which usually names the venue and its address.
//
// So before a clip is accepted, its page text is read and the same rule is applied to it:
//   · the whole head name of the venue is there, AND
//   · the area of the venue's own address is named — or, for a strong name, the venue's own city is named in the words (a hashtag
//     like "#littlesaigon" is not a place named).
// A page that cannot be read is NOT evidence against the clip: it keeps the verdict the snippet already gave (`null` → caller accepts).

export type PageTextFetcher = (url: string) => Promise<string | null>

const TIMEOUT_MS = 3000
const MAX_BYTES = 600 * 1024
const HOSTS = /(^|\.)(tiktok\.com|youtube\.com|youtu\.be)$/

function decodeEntities(s: string): string {
  return s
    .replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>')
    .replace(/&#x([0-9a-f]+);/gi, (_m, h: string) => String.fromCodePoint(parseInt(h, 16)))
    .replace(/&#(\d+);/g, (_m, d: string) => String.fromCodePoint(Number(d)))
}

function jsonString(raw: string): string {
  try { return JSON.parse(`"${raw}"`) as string } catch { return raw }
}

/** The text a clip's page carries about itself: TikTok `desc`; YouTube og:title + og:description. Pure. */
export function clipTextFromHtml(html: string): string | null {
  const parts: string[] = []
  const desc = /"desc":"((?:[^"\\]|\\.)*)"/.exec(html)
  if (desc) parts.push(jsonString(desc[1]))
  for (const prop of ['og:title', 'og:description']) {
    const m = new RegExp(`<meta[^>]+property="${prop}"[^>]+content="([^"]*)"`, 'i').exec(html)
      ?? new RegExp(`<meta[^>]+content="([^"]*)"[^>]+property="${prop}"`, 'i').exec(html)
    if (m) parts.push(decodeEntities(m[1]))
  }
  const text = parts.join('\n').trim()
  return text.length >= 5 ? text : null
}

/** Real fetcher: public tiktok/youtube pages only, 3 s, 600 KB, never throws. `null` = could not be read. */
export const fetchClipPageText: PageTextFetcher = async (url) => {
  try {
    const u = new URL(url)
    if (u.protocol !== 'https:' || !HOSTS.test(u.hostname.toLowerCase())) return null
    const res = await fetch(url, {
      redirect: 'follow',
      signal: AbortSignal.timeout(TIMEOUT_MS),
      headers: { 'user-agent': 'Mozilla/5.0 (compatible; TappyBot/1.0)', 'accept-language': 'vi,en;q=0.8' },
    })
    if (!res.ok || !HOSTS.test(new URL(res.url || url).hostname.toLowerCase())) return null
    const buf = await res.arrayBuffer()
    return clipTextFromHtml(new TextDecoder('utf-8').decode(buf.byteLength > MAX_BYTES ? buf.slice(0, MAX_BYTES) : buf))
  } catch {
    return null
  }
}

/** The page text must name the venue's whole head name AND its own area (or, strong name, its own city in words). */
export function pageTextVerifies(text: string, name: string, address: string | null | undefined): boolean {
  if (isGenericName(name)) return false
  if (!textNamesWholeHeadName(text, '', name)) return false
  const areaPhrases = areaPhrasesOf(address)
  if (textNamesArea(text, '', areaPhrases)) return true
  const withoutHashtags = text.replace(/#[^\s#]+/g, ' ')
  return hasStrongName(name) && namesOwnCity(withoutHashtags, address, name)
}
