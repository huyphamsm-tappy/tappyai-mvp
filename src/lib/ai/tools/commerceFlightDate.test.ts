import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest'
import { attachCommerceLinks } from './commerce'

beforeEach(() => { vi.stubEnv('VEXERE_DIRECT_AFFILIATE', '1') })
afterEach(() => { vi.unstubAllEnvs() })

// 2/12/2026 review: when the person gave NO departure date the tool defaults one (a week away) and records it as assumed, but that default was also handed to
// Vexere's dated flight search, so the button opened a fare list for a day the person never named. The dated search is only for a date the person gave.

const NOW = new Date('2026-12-02T03:00:00Z')
type Row = Record<string, unknown>
const vexereFlight = (r: Row): string | undefined =>
  (Array.isArray(r.booking_links) ? (r.booking_links as Array<{ url?: string }>) : []).map(l => l.url ?? '').find(u => u.includes('vexere.com/vn/ve-may-bay/dat-ve-may-bay.vi'))

describe('the Vexere flight link and an assumed date', () => {
  it('a date the person gave: the dated search (from, to, date, passengers)', async () => {
    const r: Row = {}
    await attachCommerceLinks('get_flight_prices', r, { enabled: true, now: NOW, origin: 'Hà Nội', destination: 'Đà Nẵng', departDate: '2026-12-20', passengers: 2 })
    const u = vexereFlight(r)
    expect(u).toBeDefined()
    expect(u).toContain('date%5Bdepart%5D=2026-12-20')
    expect(u).toContain('passenger%5Badt%5D=2')
  })
  it('🚨 no date given: no dated Vexere search is built from the assumed default', async () => {
    const r: Row = {}
    await attachCommerceLinks('get_flight_prices', r, { enabled: true, now: NOW, origin: 'Hà Nội', destination: 'Đà Nẵng' })
    expect(vexereFlight(r)).toBeUndefined()
  })
})
