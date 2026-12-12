import { describe, expect, it } from 'vitest'
import { en, vi } from './landing'
import { BRAND } from '@/lib/share/openGraph'

// Public positioning contract for /startup (owner brief 2026-12-10).
describe('landing dictionary — positioning and availability', () => {
  it('has the same keys in English and Vietnamese', () => {
    expect(Object.keys(vi).sort()).toEqual(Object.keys(en).sort())
  })

  it('has no empty strings', () => {
    for (const dict of [en, vi]) for (const [k, v] of Object.entries(dict)) expect(v.trim(), k).not.toBe('')
  })

  it('no longer says the mobile apps are under development', () => {
    const stale = /under (active )?development|release[- ]candidate|đang được phát triển|bản phát hành thử|coming soon|sắp có/i
    for (const dict of [en, vi]) for (const [k, v] of Object.entries(dict)) expect(v, k).not.toMatch(stale)
  })

  it('states availability on web, Google Play and the App Store', () => {
    expect(en['landing.what.p2']).toMatch(/Google Play/)
    expect(en['landing.what.p2']).toMatch(/App Store/)
    expect(vi['landing.what.p2']).toMatch(/Google Play/)
    expect(vi['landing.what.p2']).toMatch(/App Store/)
  })

  it('names the confirmed partners and makes no traction claim', () => {
    const all = Object.values(en).join(' ')
    for (const name of ['Google for Startups', 'Anthropic', 'Agoda', 'Vexere', 'Lazada']) expect(all).toContain(name)
    expect(all).not.toMatch(/product-market fit|\d+\s?(million|users)|testimonial/i)
  })

  it('carries the journey and five pillars', () => {
    for (const k of ['intelligence', 'discovery', 'tools', 'social', 'experience']) {
      expect(en[`landing.pillar.${k}.title`]).toBeTruthy()
      expect(vi[`landing.pillar.${k}.desc`]).toBeTruthy()
    }
    for (const k of ['discover', 'understand', 'compare', 'decide', 'act']) expect(en[`landing.journey.${k}`]).toBeTruthy()
  })

  it('positioning line is the one the site metadata uses', () => {
    expect(BRAND.positioning.en).toContain('Vietnam-first Personal AI Agent')
    expect(BRAND.positioning.vi).toContain('trợ lý AI cá nhân')
  })
})
