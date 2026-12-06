// 6/12/2026 (owner, for web and iOS): a question that COMPARES several subjects gets, whatever the domain, one profile card per subject and ONE comparison table whose columns are those subjects.
//
// Found on a real answer ("So sánh Kim Tae-hee với Han So-hee ai đẹp hơn"): the presentation held one `profiles` card (Han So-hee) and no table, while the other subject sat only in the entity card.
// Both blocks are DECLARED by the model, then thinned by the fact check (a point the lookups do not support is dropped, and with it a subject or the whole table), and the server only built
// profiles when the model declared none. Nobody completed a comparison that came out short.
//
// The understanding step already names the kind of question (`answer_shape: 'comparison'`) and the subjects it mentions (the entity card). This is the completion that rests on those two facts:
//   · profiles: one item per subject of the card. A subject the model's block already carries keeps the model's (richer) item; the others are built from Wikipedia / Wikidata (entityProfilesBlock.ts).
//   · compare: when no table survived, one is built from the profile items themselves: columns = the subjects, rows = the facts (labels) the cards carry; a subject without that fact gets "—".
// Nothing here is model-written or invented: the words are the cards' own. No domain, name or phrase is listed: the kind comes from the understanding, the subjects from the card.
import type { MediaBlock, MediaEntity } from '@/lib/media/mediaHosts'
import { parsePresentation, type CompareRow, type Presentation, type PresentationBlock, type ProfileItem } from '@/lib/presentation/contract'
import type { UiLang } from '@/lib/entity/wikiFacts'
import type { SubjectImage } from '@/lib/answerDoc/subjectImages'
import { ENTITY_PROFILES_BLOCK_ID, itemOf, type EntityProfilesDeps } from './entityProfilesBlock'

export const ENTITY_COMPARE_BLOCK_ID = 'entity-compare'
const MAX_SUBJECTS = 6
const MAX_COMPARE_ROWS = 8
const NONE = '—'

const key = (s: string): string => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/g, 'd').replace(/[^a-z0-9]+/g, ' ').trim()
const sameSubject = (a: string, b: string): boolean => { const x = key(a), y = key(b); return !!x && !!y && (x === y || x.includes(y) || y.includes(x)) }
/** The "About" lead of a card's introduction is prose, not a fact two subjects can be compared on. */
const PROSE_LEAD = /^(giới thiệu|about)$/i

type Block<T extends PresentationBlock['type']> = Extract<PresentationBlock, { type: T }>

/** The compare block of the profile items: columns = subjects, rows = the facts the cards carry (most shared first). Null when the cards share no fact to compare. */
export function compareFromProfiles(items: readonly ProfileItem[], id = ENTITY_COMPARE_BLOCK_ID): Block<'compare'> | null {
  if (items.length < 2 || items.length > 6) return null
  const labels = new Map<string, { label: string; count: number; first: number; by: Map<number, string> }>()
  items.forEach((it, col) => {
    it.points.forEach((p, i) => {
      if (!p.lead || PROSE_LEAD.test(p.lead.trim())) return
      const k = key(p.lead)
      if (!k) return
      const e = labels.get(k) ?? { label: p.lead.trim(), count: 0, first: col * 100 + i, by: new Map<number, string>() }
      if (!e.by.has(col)) { e.by.set(col, p.text); e.count++ }
      labels.set(k, e)
    })
  })
  const ordered = [...labels.values()].sort((a, b) => b.count - a.count || a.first - b.first).slice(0, MAX_COMPARE_ROWS)
  if (!ordered.length) return null
  const rows: CompareRow[] = ordered.map(e => ({ label: e.label, cells: items.map((_, col) => e.by.get(col) ?? NONE) }))
  return { id, type: 'compare', columns: items.map(i => i.name.slice(0, 60)), rows }
}

export interface ComparisonCompletion { presentation: Presentation; images: SubjectImage[] }

/**
 * The completed presentation of a comparison turn, or null when nothing needs completing (not a comparison, fewer than two subjects, or a client that did not ask for the server's blocks while
 * the model declared none). `sent` = the presentation already sent this turn (declared blocks, after the fact check); `card` = the entity card of the turn.
 */
export async function completeComparison(a: { shape: string | undefined; sent: Presentation | null | undefined; card: MediaBlock | null; ui: UiLang; serverProfiles: boolean; deps?: EntityProfilesDeps }): Promise<ComparisonCompletion | null> {
  if (a.shape !== 'comparison' || !a.card) return null
  const entities: MediaEntity[] = a.card.kind === 'entities' ? a.card.entities.slice(0, MAX_SUBJECTS) : a.card.kind === 'entity' ? [a.card.entity] : []
  if (entities.length < 2) return null
  const sentBlocks = a.sent?.blocks ?? []
  const sentProfiles = sentBlocks.find((b): b is Block<'profiles'> => b.type === 'profiles')
  const sentCompare = sentBlocks.find((b): b is Block<'compare'> => b.type === 'compare')
  // a client that never asked for the server's blocks and got none declared is left as it is (its own entity row draws the subjects)
  if (!sentProfiles && !a.serverProfiles) return null

  const declared = sentProfiles?.items ?? []
  const built = await Promise.all(entities.map(async e => {
    const have = declared.find(d => sameSubject(d.name, e.name))
    if (have) return { item: have, entity: e, fromServer: false }
    const item = await itemOf(e, a.ui, a.deps ?? {}).catch(() => null)
    return item ? { item, entity: e, fromServer: true } : null
  }))
  const ordered = built.filter((x): x is NonNullable<typeof x> => !!x)
  // a declared item the card does not name (a third subject the model knew) keeps its place after the card's subjects
  const extra = declared.filter(d => !entities.some(e => sameSubject(d.name, e.name)))
  const items: ProfileItem[] = [...ordered.map(x => x.item), ...extra].slice(0, MAX_SUBJECTS)
  if (items.length < 2) return null

  const blocks: PresentationBlock[] = []
  for (const b of sentBlocks) {
    if (b.type === 'profiles') blocks.push({ ...b, items })
    else blocks.push(b)
  }
  if (!sentProfiles) blocks.push({ id: ENTITY_PROFILES_BLOCK_ID, type: 'profiles', items })
  if (!sentCompare) {
    const table = compareFromProfiles(items)
    if (table) blocks.push(table)
  }
  const presentation = parsePresentation({ v: 1, blocks })
  if (!presentation) return null
  const added = new Set(ordered.filter(x => x.fromServer).map(x => x.item.name))
  const images = ordered.filter(x => added.has(x.item.name) && typeof x.entity.image === 'string').map(x => ({ name: x.entity.name, src: x.entity.image as string }))
  return { presentation, images }
}
