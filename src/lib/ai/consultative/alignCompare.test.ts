import { describe, it, expect } from 'vitest'
import { alignCompareToSubjects } from './comparisonCompletion'
import type { Presentation } from '@/lib/presentation/contract'

// 6/12/2026 (owner): the columns of a comparison table are the subjects the person asked to compare. A table whose columns are the individual listings a tool returned
// is regrouped by the SERVER, for any question and any domain; nothing here names a brand, a store or a category.

const listings: Presentation = {
  v: 1,
  blocks: [{
    id: 'cmp', type: 'compare',
    columns: ['Case Zagg London', 'Case Alpha Pathfinder', 'Case Alpha Plyo', 'Case Beta Kajuk'],
    rows: [
      { label: 'Giá', cells: ['765.000đ', '1,4 triệu', '1,5 triệu', '1 triệu'] },
      { label: 'Điểm', cells: ['5', '4.8', '4.8', '4.6'] },
    ],
    pick: 3,
  }],
}

describe('alignCompareToSubjects', () => {
  it('regroups listing columns into one column per named subject; a subject with no listing gets "—"', () => {
    const r = alignCompareToSubjects(listings, 'comparison', ['Alpha', 'Beta', 'Gamma'])
    expect(r.changed).toBe(true)
    const t = r.presentation!.blocks[0] as Extract<Presentation['blocks'][number], { type: 'compare' }>
    expect(t.columns).toEqual(['Alpha', 'Beta', 'Gamma'])
    expect(t.rows[0].cells).toEqual(['1,4 triệu · 1,5 triệu', '1 triệu', '—'])
    expect(t.rows[1].cells).toEqual(['4.8', '4.6', '—'])
    expect(t.pick).toBe(1) // the recommended listing belonged to the second subject
  })
  it('a table whose columns already are the subjects is left alone', () => {
    const own: Presentation = { v: 1, blocks: [{ id: 'c', type: 'compare', columns: ['Alpha', 'Beta'], rows: [{ label: 'Giá', cells: ['1', '2'] }] }] }
    const r = alignCompareToSubjects(own, 'comparison', ['Alpha', 'Beta'])
    expect(r.changed).toBe(false)
    expect(r.presentation).toBe(own)
  })
  it('not a comparison, fewer than two subjects, or fewer than two subjects found in the columns: untouched', () => {
    expect(alignCompareToSubjects(listings, 'list', ['Alpha', 'Beta']).changed).toBe(false)
    expect(alignCompareToSubjects(listings, 'comparison', ['Alpha']).changed).toBe(false)
    expect(alignCompareToSubjects(listings, 'comparison', ['Alpha', 'Delta', 'Gamma']).changed).toBe(false)
  })
  it('matches whole words only: a short subject never matches inside another word', () => {
    const t: Presentation = { v: 1, blocks: [{ id: 'c', type: 'compare', columns: ['Alphabet one', 'Betamax two'], rows: [{ label: 'x', cells: ['1', '2'] }] }] }
    expect(alignCompareToSubjects(t, 'comparison', ['Alpha', 'Beta']).changed).toBe(false)
  })
  it('no presentation: nothing to do', () => {
    expect(alignCompareToSubjects(null, 'comparison', ['Alpha', 'Beta']).changed).toBe(false)
  })
})
