import { describe, it, expect } from 'vitest'
import { existsSync } from 'node:fs'
import { planArtSrc } from './planArt'
import { PLAN_CONFIG } from '@/lib/plans/planConfig'

// Owner 29/11/2026 (screenshot): the account page showed a broken image next to "Tappy". The card asked for /subscription/<plan id>.webp, but only the character files exist (momo, coco, tappy,
// milo, sunny): a Tappy plan is `promax1m` / `promax3m`, so /subscription/promax1m.webp is a 404. The art is the plan's CHARACTER (its label), like the plans page uses.

describe('planArtSrc', () => {
  it.each([
    ['promax1m', '/subscription/tappy.webp'],
    ['promax3m', '/subscription/tappy.webp'],
    ['coco', '/subscription/coco.webp'],
    ['momo', '/subscription/coco.webp'],
    ['pip', '/subscription/momo.webp'],
    ['milo', '/subscription/milo.webp'],
    ['sunny', '/subscription/sunny.webp'],
  ])('%s -> %s', (id, src) => expect(planArtSrc(id)).toBe(src))

  it('falls back to the Tappy art for a plan with no character (legacy Pro) or an unknown id', () => {
    expect(planArtSrc('pro')).toBe('/subscription/tappy.webp')
    expect(planArtSrc('whatever')).toBe('/subscription/tappy.webp')
  })

  it('every paid or legacy plan resolves to a file that really exists in /public', () => {
    for (const id of Object.keys(PLAN_CONFIG)) {
      expect(existsSync(`public${planArtSrc(id)}`), `${id} -> ${planArtSrc(id)}`).toBe(true)
    }
  })
})
