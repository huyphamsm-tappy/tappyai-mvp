import { normalizeVN } from '@/lib/ai/intent'

// ── WHICH PLACE IS THIS SEARCH RESULT ABOUT — OR IS IT ABOUT NONE OF THEM? ───
//
// Extracted verbatim from `tiktokAttribution.ts`, which derived and measured
// every rule below against a real production batch. It lives here because a
// SECOND consumer needs exactly the same judgement and must not re-implement it:
//
//   · TikTok review links — "is this video about this restaurant?"
//   · Price snippets      — "is this price about this restaurant, or about the
//                            whole area the user searched?"
//
// Both come from ONE batch query, so in both cases a result belongs to the
// SEARCH, not to any row, until its own text names a specific place.
//
// 🔑 THE RULES ARE NOT RE-DERIVED HERE. See `tiktokAttribution.ts` for the
// measurements behind each one; the short version:
//   1. Only tokens used by exactly ONE place in the batch can identify it —
//      every place is a "Bún Bò …", so shared tokens attribute everything to
//      everything.
//   2. Whole WORDS, never substrings ("cacao" ⊅ "cao", "city" ⊅ "ty").
//   3. A token must be >= MIN_DISTINCTIVE_LENGTH to carry identity.
//   4. A decorated Vietnamese spelling matches only itself ("tiện" is not a way
//      of writing "Tiền"); undecorated ASCII may match anything.
//   5. All distinctive tokens must appear in ONE clause — a name does not
//      straddle a comma.
// Silence is the safe outcome: an unattributed result stays batch-level.

/** Words that never identify anything, whatever the batch looks like. */
const STOPWORDS = new Set([
  'quan', 'quan an', 'nha hang', 'tiem', 'cua hang', 'chi nhanh', 'cn', 'co so',
  'the', 'and', 'restaurant', 'cafe', 'coffee', 'shop', 'store', 'review',
])

/**
 * Strip diacritics, so "Ngọc" and "NGOC" become the same token.
 *
 * 🚨 `normalizeVN` strips diacritics but does NOT lowercase — measured, not assumed. Case folding
 * lives in `wordsOf` instead, because that is where spellings are produced and spellings have to be
 * comparable to each other, not only to their folded form.
 */
export const fold = (s: string): string => normalizeVN(s)

/** True when a word is spelled with Vietnamese marks (or đ) rather than plain ASCII. */
const isDecorated = (word: string): boolean => normalizeVN(word) !== word

/**
 * Every word of a string, keeping its diacritics. Case is folded here and nowhere else.
 *
 * Unicode-aware on purpose: splitting on `[^a-z0-9]` would cut "đường" into pieces.
 *
 * 🚨 COMPOSED FIRST (NFC). Serper delivers some names in DECOMPOSED form (NFD:
 * "Giãn" = "Gia" + U+0303 + "n"), and a combining mark is `\p{M}`, not `\p{L}` —
 * so the split cut "Giãn" into "gia" + "n", the token "gia" looked unique in the
 * batch, and "Thư Giãn" (a segment of "SPA Cô Chủ Nhỏ | … - Thư Giãn - …") became
 * a distinctive alias that matched the user's own words (2026-09-17 G2 replay).
 * The same cut corrupted the L3 distinctive-token set for every NFD name.
 */
export const wordsOf = (text: string): string[] =>
  text.normalize('NFC').toLowerCase().split(/[^\p{L}\p{N}]+/u).filter(Boolean)

/**
 * A place name as `folded token -> the spellings the name itself uses`.
 *
 * The raw spellings are kept because they are the only thing separating "Tiền" from "tiện" once
 * diacritics are folded away.
 */
export const namePartsOf = (name: string): Map<string, Set<string>> => {
  const parts = new Map<string, Set<string>>()
  for (const raw of wordsOf(name)) {
    const token = fold(raw)
    if (token.length < 2 || STOPWORDS.has(token)) continue
    const spellings = parts.get(token) ?? new Set<string>()
    spellings.add(raw)
    parts.set(token, spellings)
  }
  return parts
}

/** Shortest token allowed to carry identity — derived from the measured batch, see tiktokAttribution. */
export const MIN_DISTINCTIVE_LENGTH = 3

/**
 * Punctuation that ends a clause, and therefore ends a name.
 *
 * Hyphen, pipe and slash are NOT here on purpose: real place names contain them.
 */
const CLAUSE_BREAK = /[,;:.!?…"'“”‘’«»()[\]{}\n\r]+/

/**
 * The text cut into clauses, each clause a map of `folded token -> spellings seen`.
 *
 * Title and snippet are joined by a newline, which CLAUSE_BREAK treats as a break, so a name can
 * never be assembled out of one word in the title and another in the snippet.
 */
export const clausesOf = (title: string, snippet: string): Array<Map<string, Set<string>>> =>
  `${title}\n${snippet}`
    .split(CLAUSE_BREAK)
    .map((clause) => {
      const words = new Map<string, Set<string>>()
      for (const raw of wordsOf(clause)) {
        const token = fold(raw)
        if (!token) continue
        const spellings = words.get(token) ?? new Set<string>()
        spellings.add(raw)
        words.set(token, spellings)
      }
      return words
    })
    .filter((words) => words.size > 0)

/**
 * Does this clause contain `token` spelled in a way that can be the place's own word?
 *
 * Plain ASCII always can — Serper titles are frequently undecorated, and "NGOC HAN" is a real match
 * for "Ngọc Hân". A decorated spelling can only be the place's if it IS the place's.
 */
export function tokenPresent(clause: Map<string, Set<string>>, token: string, spellings: Set<string>): boolean {
  const seen = clause.get(token)
  if (!seen) return false
  for (const raw of seen) {
    if (!isDecorated(raw) || spellings.has(raw)) return true
  }
  return false
}

// ── VERIFIED ATTRIBUTION: NAME *AND* AREA ───────────────────────────────────
//
// `textNamesPlace` accepts a text when the place's DISTINCTIVE tokens are all present — for a name
// like "Quán Nhà" that is the single everyday word "nhà", and any clip whose title says "nhà" was
// attributed to that venue. Verified attribution (the review button) therefore needs more:
//   1. the venue's head name is not made only of generic words,
//   2. EVERY meaningful token of the head name sits in one clause of the text,
//   3. the text also names the AREA the venue is in (street / ward / district from its own address).
// A text that cannot pass all three proves nothing, and nothing is the right answer.

const ADMIN_PREFIX = new Set(['quan', 'huyen', 'phuong', 'xa', 'thi', 'duong', 'pho', 'tp'])
const COUNTRY_SEGMENT =/^(viet ?nam|vietnam)$/

/** Folded lower-case words with the Vietnamese district/ward abbreviations spelled out ("q6" → "quan 6"). */
const areaWords = (text: string): string[] =>
  fold(text.normalize('NFC').toLowerCase())
    .replace(/\b(q|quan)\.?\s*(\d{1,2})\b/g, 'quan $2')
    .replace(/\b(p|phuong)\.?\s*(\d{1,2})\b/g, 'phuong $2')
    .split(/[^a-z0-9]+/)
    .filter(Boolean)

/**
 * The area phrases a venue's own address supplies: its street, ward and district — everything but the
 * house number, the city/province (too broad to tell two venues apart) and the country.
 */
export function areaPhrasesOf(address: string | null | undefined, opts: { includeCity?: boolean } = {}): string[][] {
  if (!address) return []
  const segs = address.split(',').map(s => s.trim()).filter(Boolean)
  while (segs.length && COUNTRY_SEGMENT.test(fold(segs[segs.length - 1].toLowerCase()).replace(/\s+/g, ' '))) segs.pop()
  if (segs.length >= 3 && !opts.includeCity) segs.pop()
  const phrases: string[][] = []
  for (const seg of segs) {
    let words = areaWords(seg)
    while (words.length && /^\d+[a-z]?$/.test(words[0]) && words.length > 1) words = words.slice(1)
    // "Quận Phú Nhuận" is written "Phú Nhuận" in a title; "Quận 6" keeps its prefix (the number is the name).
    if (words.length > 1 && ADMIN_PREFIX.has(words[0]) && !/^\d/.test(words[1])) words = words.slice(1)
    if (words.length > 2 && words[0] === 'thanh' && words[1] === 'pho') words = words.slice(2)
    if (words.length === 0) continue
    if (words.length === 1 && (words[0].length < (opts.includeCity ? 3 : 4) || /^\d+$/.test(words[0]))) continue
    phrases.push(words)
  }
  return phrases
}

/** Does the text name one of the venue's area phrases — as consecutive words, or glued ("#quan6")? */
export function textNamesArea(title: string, snippet: string, phrases: readonly string[][]): boolean {
  if (phrases.length === 0) return false
  const words = areaWords(`${title}\n${snippet}`)
  const glued = new Set(words)
  for (const phrase of phrases) {
    if (glued.has(phrase.join(''))) return true
    for (let i = 0; i + phrase.length <= words.length; i++) {
      if (phrase.every((w, k) => words[i + k] === w)) return true
    }
  }
  return false
}

/** Words that identify nothing by themselves — a venue named only with these cannot be verified. */
export function isGenericName(name: string): boolean {
  const head = fold(name.split(/\s[-–|]\s|[,;:()]/)[0] ?? name).toLowerCase()
  const tokens = wordsOf(head).map(fold).filter(t => t.length >= 2 && !STOPWORDS.has(t))
  return tokens.length === 0 || tokens.every(t => COMMON_TOKENS.has(t))
}

/**
 * A head name that carries identity by itself: two or more meaningful words, at least one of them a real word
 * (4+ letters, not a category/city word). Such a name, written whole in a clip's own text, identifies the venue
 * even when the clip does not say where it is — as long as the text does not place it somewhere else.
 */
export function hasStrongName(name: string): boolean {
  const head = name.split(/\s[-–|]\s|[,;:()]/)[0] ?? name
  const tokens = [...namePartsOf(head).keys()]
  return tokens.length >= 2 && tokens.some(t => t.length >= 4 && !COMMON_TOKENS.has(t))
}

/** Does ONE clause of the text carry every meaningful token of the venue's head name? */
export function textNamesWholeHeadName(title: string, snippet: string, name: string): boolean {
  const head = name.split(/\s[-–|]\s|[,;:()]/)[0] ?? name
  const parts = namePartsOf(head)
  if (parts.size === 0) return false
  return clausesOf(title, snippet).some(clause =>
    [...parts].every(([t, spellings]) => tokenPresent(clause, t, spellings)))
}

/** A place and the tokens that distinguish it from the others in the same batch. */
export interface PlaceTokens {
  name: string
  parts: Map<string, Set<string>>
  /** Tokens used by exactly one place in the batch, long enough to identify. Empty ⇒ unmatchable. */
  distinctive: string[]
}

/**
 * Work out, for one batch, which tokens can identify each place.
 *
 * 🔑 SELF-CALIBRATING. Frequency is counted across THIS batch, so the same word
 * can be distinctive in one search and useless in the next. A place left with no
 * distinctive token is simply never attributed.
 */
export function placeTokensFor(placeNames: readonly string[]): PlaceTokens[] {
  const frequency = new Map<string, number>()
  const parsed = placeNames.map((name) => {
    const parts = namePartsOf(name)
    for (const t of parts.keys()) frequency.set(t, (frequency.get(t) ?? 0) + 1)
    return { name, parts }
  })
  return parsed.map(({ name, parts }) => ({
    name,
    parts,
    distinctive: [...parts.keys()].filter(
      (t) => frequency.get(t) === 1 && t.length >= MIN_DISTINCTIVE_LENGTH,
    ),
  }))
}

/** Does this text name that specific place? All distinctive tokens, inside ONE clause. */
export function textNamesPlace(title: string, snippet: string, place: PlaceTokens): boolean {
  if (place.distinctive.length === 0) return false
  for (const clause of clausesOf(title, snippet)) {
    if (place.distinctive.every((t) => tokenPresent(clause, t, place.parts.get(t) as Set<string>))) {
      return true
    }
  }
  return false
}

/**
 * The single place this text is about, or null when it is about none of them —
 * or about more than one, which is the same thing for attribution purposes.
 *
 * 🚨 TWO MATCHES IS NOT A MATCH. A listicle titled "Top 10 quán bún bò Quận 1"
 * that happens to name three of the batch's restaurants is evidence about the
 * AREA, not about any one of them. Returning the first would be the `i === 0`
 * bug in a new costume.
 */
export function placeNamedBy(
  title: string | null | undefined,
  snippet: string | null | undefined,
  places: readonly PlaceTokens[],
): string | null {
  const named = places.filter((p) => textNamesPlace(title ?? '', snippet ?? '', p))
  return named.length === 1 ? named[0].name : null
}

// ── G1 · Attribution ladder (PLACE_GUARD_ATTRIBUTION_V2) ──────────────────────
//
// `textNamesPlace` above is the ONLY way the place-claim guard could tie a sentence
// to a venue, and it needs DISTINCTIVE tokens (tokens no other name in the batch
// carries) all inside ONE clause. Three real name shapes defeat it — chains whose
// branches share every token ("MASSAGE HẠ SPA QUẬN 1" / "MASSAGE HẠ SPA Tân Bình"),
// names with an address glued on ("Vua Chả Cá - Số 42-44-46 Trần Hưng Đạo, Q.1"),
// and sub-titled names ("QUÁN ĂN NGON - Nguyên Sinh Bistro - est. 1942"). Measured
// on the 2026-09-17 V3 baseline: the guard then deleted the decision sentence and
// left fragments, or nothing at all (#15-r1: 46 chars delivered of 441 tokens).
//
// The ladder below finds the venue a sentence is about by identity first and
// tokens last. It changes HOW attribution is found, never WHETHER an unsupported
// claim may stay: a sentence no level can tie to exactly one venue is still
// unattributable, and the guard still removes its claims.

/** Tokens too generic to identify a venue on their own (a superset of STOPWORDS). */
const COMMON_TOKENS = new Set<string>([
  ...STOPWORDS,
  'spa', 'massage', 'nha', 'hang', 'quan', 'an', 'cafe', 'coffee', 'ca', 'phe', 'tra', 'sua',
  'bar', 'pub', 'karaoke', 'cinema', 'rap', 'phim', 'hotel', 'khach', 'san', 'resort', 'homestay',
  'food', 'kitchen', 'bistro', 'house', 'garden', 'sai', 'gon', 'saigon', 'hcm', 'tp', 'thanh', 'pho',
  'district', 'q', 'so', 'duong', 'street', 'com', 'bun', 'mi', 'lau', 'nuong', 'chay', 'ngon',
])

export type AttributionLevel = 'L1' | 'L2' | 'L2p' | 'L3' | 'L4'

export interface PlaceAttribution {
  name: string
  level: AttributionLevel
}

/** Diacritics stripped, lower-cased, markdown/punctuation folded to single spaces, padded. */
export function foldForContainment(text: string): string {
  const folded = fold(text.toLowerCase())
    .replace(/[*_`~]+/g, ' ')
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim()
  return folded ? ` ${folded} ` : ''
}

const foldedTokens = (text: string): string[] => wordsOf(text).map(fold).filter(t => t.length >= 2)
const nonCommon = (tokens: readonly string[]): string[] => tokens.filter(t => !COMMON_TOKENS.has(t))
const nonStop = (tokens: readonly string[]): string[] => tokens.filter(t => !STOPWORDS.has(t))

/**
 * Segments of a venue name as providers write them: "Head - Sub, Address (note)".
 * A house number followed by a capitalised street word also opens a segment
 * ("BÒ TƠ QUÁN MỘC 486 Nguyễn Thị Minh Khai" → head "BÒ TƠ QUÁN MỘC"): Serper glues
 * the address on with a bare space, and the model quotes the head alone.
 */
const SEGMENT_BREAK = /\s[-–|]\s|[,;:()[\]]|\s-\s?|\s?-\s|\s(?=\d{1,4}[A-Za-z]?(?:\/\d+)?\s+\p{Lu})/u
export function nameSegments(name: string): string[] {
  return name.split(SEGMENT_BREAK).map(s => s.trim()).filter(Boolean)
}

/**
 * Can this string identify a venue on its own? Two tokens, or one token nobody
 * else's category word could be ("Spa" alone, "Cafe" alone never qualify).
 */
const identifying = (s: string): boolean => {
  const all = nonStop(foldedTokens(s))
  return all.length >= 2 || nonCommon(all).length >= 1
}

/**
 * Aliases a model may use for a name: its head segment (L2) and any other segment
 * (L2′). An alias counts only when it carries ≥ 2 tokens outside COMMON_TOKENS
 * (the owner rule said non-stop-word; the wider common list is used because
 * "QUÁN ĂN NGON" and "Cafe Sài Gòn" — the owner's own examples — are made of
 * category and city words that STOPWORDS alone does not cover) and is not the
 * whole name. Uniqueness across the batch is enforced by the caller.
 */
export function aliasesOf(name: string): { head: string | null; segments: string[] } {
  const segs = nameSegments(name)
  const full = foldForContainment(name)
  const ok = (s: string): boolean => nonCommon(foldedTokens(s)).length >= 2 && foldForContainment(s) !== full
  const head = segs.length > 1 && ok(segs[0]) ? segs[0] : null
  const segments = segs.slice(1).filter(ok)
  return { head, segments }
}

/**
 * Which ONE venue (of `names`) is this sentence about — by identity first, tokens last.
 * Levels are tried in order. An IDENTITY level (L1, L2, L2′) that matches two or
 * more venues means the sentence names several ("A và B đều ở gần") and the answer
 * is null — a token level below must not pick one of them. A TOKEN level (L3, L4)
 * that matches several is merely noisy and the next level is tried; nothing at any
 * level → null (unattributable).
 */
/**
 * EVERY venue a sentence names by identity (L1 full name, L2 head, L2′ segment) —
 * for a comparison sentence ("A (4.3⭐, 9.369 đánh giá) hoặc B (4.9⭐, 3.869 đánh giá)")
 * that `attributePlace` rightly refuses to pin on one venue. Verification-only: the
 * guard checks each stated number against the union of these venues' evidence.
 */
/**
 * The aliases that identify each venue WITHIN THIS BATCH: a head or segment alias
 * counts only when it is owned by one name and carries at least one non-common
 * token that appears in no other venue's name.
 *
 * 🚨 MEASURED 2026-09-17 (G2 replay): "Landmark 81" — a segment of "KATINAT … -
 * Landmark 81" — was unique as an alias but sits inside "RuNam Vincom Landmark 81"
 * and "Highlands Coffee Vincom Landmark 81", so every sentence about the mall was
 * attributed to KATINAT and the Pick's own sentence became "two venues" (null).
 * "Thư Giãn" — a segment of "SPA Cô Chủ Nhỏ | Trị Liệu - Thư Giãn - …" — matched
 * the user's own word ("spa thư giãn") in unrelated sentences. A service word or a
 * landmark shared with another name identifies nothing.
 */
function batchAliases(names: readonly string[]): { heads: Map<string, string>; segs: Map<string, string[]> } {
  const tokenOwners = new Map<string, Set<string>>()
  for (const n of names) for (const t of new Set(nonCommon(foldedTokens(n)))) tokenOwners.set(t, (tokenOwners.get(t) ?? new Set()).add(n))
  const distinctiveFor = (alias: string, n: string): boolean => nonCommon(foldedTokens(alias)).some(t => tokenOwners.get(t)?.size === 1 && tokenOwners.get(t)!.has(n))
  const owners = new Map<string, Set<string>>()
  const raw = new Map<string, { head: string | null; segments: string[] }>()
  for (const n of names) {
    const a = aliasesOf(n); raw.set(n, a)
    for (const al of [a.head, ...a.segments]) if (al) { const f = foldForContainment(al); owners.set(f, (owners.get(f) ?? new Set()).add(n)) }
  }
  const ok = (al: string, n: string): boolean => owners.get(foldForContainment(al))?.size === 1 && distinctiveFor(al, n)
  const heads = new Map<string, string>()
  const segs = new Map<string, string[]>()
  for (const n of names) {
    const a = raw.get(n)!
    if (a.head && ok(a.head, n)) heads.set(n, foldForContainment(a.head))
    segs.set(n, a.segments.filter(sg => ok(sg, n)).map(foldForContainment))
  }
  return { heads, segs }
}

export function placesNamedIn(sentence: string, names: readonly string[]): string[] {
  const hay = foldForContainment(sentence)
  if (!hay) return []
  const { heads, segs } = batchAliases(names)
  const out = new Set<string>()
  for (const n of names) {
    const f = foldForContainment(n)
    if (f.length > 2 && identifying(n) && hay.includes(f)) { out.add(n); continue }
    const h = heads.get(n)
    if (h && hay.includes(h)) { out.add(n); continue }
    if ((segs.get(n) ?? []).some(sg => hay.includes(sg))) out.add(n)
  }
  return [...out]
}

export function attributePlace(sentence: string, names: readonly string[]): PlaceAttribution | null {
  const hay = foldForContainment(sentence)
  if (!hay) return null
  const one = (matches: string[], level: AttributionLevel): PlaceAttribution | null =>
    matches.length === 1 ? { name: matches[0], level } : null

  // L1 — the full normalised name appears in the sentence. A name that is a single
  // category word ("Spa") cannot identify anything and is skipped.
  const l1 = [...new Set(names.filter(n => { const f = foldForContainment(n); return f.length > 2 && identifying(n) && hay.includes(f) }))]

  // L2 / L2′ — a batch-unique, distinctive alias (head, then other segments) appears in the sentence.
  const { heads, segs } = batchAliases(names)
  const l2 = [...new Set(names.filter(n => { const h = heads.get(n); return !!h && hay.includes(h) }))]
  const l2p = [...new Set(names.filter(n => (segs.get(n) ?? []).some(sg => hay.includes(sg))))]
  // 🚨 THE IDENTITY LEVELS ARE JUDGED TOGETHER. Taking a lone L1 hit before looking
  // at L2 pinned "**BÒ TƠ QUÁN MỘC** (200-400k) hoặc **SOO COFFEE** (100-200k)" on
  // SOO COFFEE (the only full name present) and judged both prices against its
  // band. A sentence that names two venues by ANY identity level names two venues.
  const identity = new Set([...l1, ...l2, ...l2p])
  if (identity.size > 1) return null
  // L3 — the existing distinctive-tokens-in-one-clause rule. Computed here too:
  // "Mặc dù MOON COFFEE AND APARTMENT có rating cao hơn, nhưng RuNam vượt trội" names
  // MOON by full name and RuNam by its distinctive token — a comparison, so the
  // sentence is about neither, and the subject stays with the sentence before it.
  const tokens = placeTokensFor(names)
  const l3 = [...new Set(tokens.filter(t => textNamesPlace(sentence, '', t)).map(t => t.name))]
  if (identity.size === 1 && l3.some(n => !identity.has(n))) return null
  const r1 = one(l1, 'L1'); if (r1) return r1
  const r2 = one(l2, 'L2'); if (r2) return r2
  const r2p = one(l2p, 'L2p'); if (r2p) return r2p
  const r3 = one(l3, 'L3'); if (r3) return r3

  // L4 — every token of the name (minus stop-words) is somewhere in the sentence.
  // Owner rule: only for names with ≥ 3 tokens or ≥ 1 non-common token, and the
  // subset test runs on the non-common tokens when there are any (a shared
  // "quán"/"spa" in the sentence must not vote).
  const sentenceTokens = new Set(foldedTokens(sentence))
  const l4 = names.filter(n => {
    const all = nonStop(foldedTokens(n))
    const nc = nonCommon(all)
    if (all.length < 3 && nc.length === 0) return false
    const probe = nc.length > 0 ? nc : all
    return probe.length > 0 && probe.every(t => sentenceTokens.has(t))
  })
  return one([...new Set(l4)], 'L4')
}
