import { areaPhrasesOf, hasStrongName, isGenericName, textNamesArea, textNamesWholeHeadName } from './placeAttribution'
import { namesOwnCity } from './tiktokAttribution'
import { cityInText, textNamesCity, VIETNAM_CITIES } from '@/lib/ai/tools/vietnamCities'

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
// A YouTube watch page is ~1.4 MB and its title / description sit at ~0.87 MB (measured 07/12), so a 600 KB cap read nothing from it.
const MAX_BYTES = 1_800_000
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

/** Real fetcher: public tiktok/youtube pages only (redirects checked by hand), 3 s, 1.8 MB cap, never throws. `null` = could not be read. */
export const fetchClipPageText: PageTextFetcher = async (url) => {
  // One log line per read (host + outcome only; never the link, the text or any user data), so a Vercel log shows WHY a page was unreadable.
  const log = (host: string, outcome: string, extra: Record<string, unknown> = {}) =>
    console.log(JSON.stringify({ type: 'tappyai_clip_page', host, outcome, ...extra }))
  let host = 'invalid'
  const t0 = Date.now()
  try {
    const u = new URL(url)
    host = u.hostname.toLowerCase().replace(/^www\./, '')
    if (u.protocol !== 'https:' || !HOSTS.test(host)) { log(host, 'host_refused'); return null }
    const signal = AbortSignal.timeout(TIMEOUT_MS)
    const headers = { 'user-agent': 'Mozilla/5.0 (compatible; TappyBot/1.0)', 'accept-language': 'vi,en;q=0.8' }
    // Redirects are followed by hand (max 3) so that NO request is ever sent to a host outside tiktok/youtube.
    let target = u
    let res: Response | null = null
    for (let hop = 0; hop <= 3; hop++) {
      res = await fetch(target.toString(), { redirect: 'manual', signal, headers })
      if (res.status < 300 || res.status >= 400) break
      const next = res.headers.get('location')
      if (!next) break
      const nu = new URL(next, target)
      if (nu.protocol !== 'https:' || !HOSTS.test(nu.hostname.toLowerCase())) { log(host, 'redirected_away', { ms: Date.now() - t0 }); return null }
      target = nu
      res = null
    }
    if (!res) { log(host, 'too_many_redirects', { ms: Date.now() - t0 }); return null }
    if (!res.ok) { log(host, 'http_error', { status: res.status, ms: Date.now() - t0 }); return null }
    // Read only as much as the cap allows, then stop: a huge body never sits in memory.
    const chunks: Uint8Array[] = []
    let bytes = 0
    const reader = res.body?.getReader()
    if (reader) {
      while (bytes < MAX_BYTES) {
        const { done, value } = await reader.read()
        if (done || !value) break
        chunks.push(value); bytes += value.byteLength
      }
      await reader.cancel().catch(() => undefined)
    } else {
      const all = new Uint8Array(await res.arrayBuffer())
      chunks.push(all.subarray(0, MAX_BYTES)); bytes = Math.min(all.byteLength, MAX_BYTES)
    }
    const merged = new Uint8Array(Math.min(bytes, MAX_BYTES))
    let off = 0
    for (const c of chunks) { const room = merged.length - off; if (room <= 0) break; merged.set(c.subarray(0, room), off); off += Math.min(c.byteLength, room) }
    const text = clipTextFromHtml(new TextDecoder('utf-8').decode(merged))
    log(host, text ? 'read' : 'no_text_in_page', { status: res.status, bytes: merged.length, ms: Date.now() - t0 })
    return text
  } catch (e) {
    log(host, (e as { name?: string })?.name === 'TimeoutError' ? 'timeout' : 'fetch_error', { ms: Date.now() - t0 })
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
  if (!hasStrongName(name) || !namesOwnCity(withoutHashtags, address, name)) return false
  // The words name the venue's own city AND another known city ("thương hiệu ở Hà Nội đã có mặt tại Vinh"): that is a branch somewhere
  // else, not this venue. Only a street / ward / district of the venue's own address settles it (the area test above).
  const home = cityInText(address ?? '')
  if (VIETNAM_CITIES.some(c => c !== home && textNamesCity(withoutHashtags, c))) return false
  // The known-city list is short (no Vinh, no Thanh Hóa…), so branch wording is the second signal: a clip that says the brand "has arrived
  // at / opened a branch in" some place, and names no street or district of this venue, is about a branch, not about this venue.
  return !BRANCH_WORDING.test(fold(withoutHashtags))
}

const BRANCH_WORDING = /\b(co mat tai|co mat o|chi nhanh|co so moi|khai truong|mo them|mo rong|da den|ra mat tai|branch|new location|now open)\b/
const fold = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/g, 'd').toLowerCase()
