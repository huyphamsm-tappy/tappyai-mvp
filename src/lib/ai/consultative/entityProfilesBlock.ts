// 3/12/2026 (owner, for the iOS app): a question about a famous person, company or place gets a STRUCTURED entity block from the server even when the model did not declare `present_blocks`.
//
// The server already knows the entity: the picture step reads it from the understanding of the question and finds its Wikipedia article (a [TAPPY_MEDIA] "entity" card). This turns that card into the
// presentation contract's own `profiles` block (name, a one-line description, a short introduction, the Wikidata facts, the sources) plus the card's picture, so a client that draws `profiles` needs
// no second code path. Nothing here is model-written: the words are Wikipedia's and the facts are Wikidata's (lib/entity/wikiFacts.ts: fixed hosts, known properties only).
// Sent only to a client that asks for it (`x-tappy-caps: profiles`), and never when the model declared a `profiles` block itself. Pure apart from the injected facts lookup; never throws.
import type { MediaBlock, MediaEntity } from '@/lib/media/mediaHosts'
import { parsePresentation, type Presentation, type ProfileItem, type ProfilePoint } from '@/lib/presentation/contract'
import { lookupWikiFacts, type WikiFacts, type UiLang } from '@/lib/entity/wikiFacts'
import type { SubjectImage } from '@/lib/answerDoc/subjectImages'

export const ENTITY_PROFILES_BLOCK_ID = 'entity-profiles'
const MAX_ENTITIES = 3
const MAX_FACT_POINTS = 5
/** A year in a fact's value (1971, 2002): the facts that carry one are the entity's timeline and come first. */
const YEAR = /(?:^|[^\d])(1[0-9]{3}|20[0-9]{2})(?:[^\d]|$)/

export interface EntityProfilesDeps { facts?: (title: string, wiki: UiLang, ui: UiLang) => Promise<WikiFacts | null> }

/** The Wikipedia language and article title of a card's link, or null when it is not an article link. */
export function wikiTitleOf(href: string | undefined): { wiki: UiLang; title: string } | null {
  try {
    const u = new URL(href ?? '')
    const m = /^(vi|en)\.wikipedia\.org$/.exec(u.hostname)
    const t = /^\/wiki\/([^/?#]+)$/.exec(u.pathname)
    if (!m || !t) return null
    return { wiki: m[1] as UiLang, title: decodeURIComponent(t[1]).replace(/_/g, ' ') }
  } catch { return null }
}

function sentences(text: string): string[] {
  return text.replace(/\s+/g, ' ').trim().split(/(?<=[.!?])\s+(?=[\p{Lu}\p{N}])/u).filter(Boolean)
}

const cut = (s: string, n: number) => (s.length <= n ? s : s.slice(0, n - 1).replace(/\s+\S*$/, '') + '…')

export async function itemOf(e: MediaEntity, ui: UiLang, deps: EntityProfilesDeps): Promise<ProfileItem | null> {
  const ref = wikiTitleOf(e.href)
  const facts = ref ? await (deps.facts ?? lookupWikiFacts)(ref.title, ref.wiki, ui).catch(() => null) : null
  const [first, ...rest] = sentences(e.summary)
  const points: ProfilePoint[] = []
  const intro = rest.join(' ')
  if (intro) points.push({ lead: ui === 'vi' ? 'Giới thiệu' : 'About', text: cut(intro, 260) })
  const withYear = (facts?.facts ?? []).filter(f => YEAR.test(f.value))
  const others = (facts?.facts ?? []).filter(f => !YEAR.test(f.value))
  for (const f of [...withYear, ...others].slice(0, MAX_FACT_POINTS)) points.push({ lead: f.label, text: f.value })
  if (!points.length && first) points.push({ text: cut(first, 260) })
  if (!points.length) return null
  return { name: e.name, ...(first ? { subtitle: cut(first, 120) } : {}), points, sources: facts ? ['Wikipedia', 'Wikidata'] : ['Wikipedia'] }
}

/**
 * The card's entities as one `profiles` block and their pictures (by name, for `tappy.subject_images.v1`). Null when the block is not an entity card or nothing usable comes out.
 */
export async function entityProfilesFromCard(block: MediaBlock | null, ui: UiLang, deps: EntityProfilesDeps = {}): Promise<{ presentation: Presentation; images: SubjectImage[] } | null> {
  if (!block || (block.kind !== 'entity' && block.kind !== 'entities')) return null
  const entities = (block.kind === 'entity' ? [block.entity] : block.entities).slice(0, MAX_ENTITIES)
  const items = (await Promise.all(entities.map(e => itemOf(e, ui, deps).catch(() => null)))).filter((x): x is ProfileItem => !!x)
  if (!items.length) return null
  const presentation = parsePresentation({ v: 1, blocks: [{ id: ENTITY_PROFILES_BLOCK_ID, type: 'profiles', items }] })
  if (!presentation) return null
  const names = new Set(items.map(i => i.name))
  const images = entities.filter(e => names.has(e.name) && typeof e.image === 'string').map(e => ({ name: e.name, src: e.image as string }))
  return { presentation, images }
}
