import { describe, it, expect, vi, afterEach } from 'vitest'
import { TappyRetrievalAdapter } from './tappyRetrievalAdapter'
import { TVI_FLAG } from '../config'

describe('TappyRetrievalAdapter — Fail-Open & Contract Invariants', () => {
  afterEach(() => {
    vi.unstubAllEnvs()
  })

  it('returns unavailable when TVI feature flag is OFF', async () => {
    vi.stubEnv(TVI_FLAG, '0')
    const adapter = new TappyRetrievalAdapter()
    const result = await adapter.query({ query: 'Quy Nhơn Bình Định' })

    expect(result.status).toBe('unavailable')
    expect(result.evidence).toEqual([])
    expect(result.warnings?.[0]).toContain('feature flag is OFF')
  })

  it('returns valid evidence with provenance when TVI is ON and query matches', async () => {
    vi.stubEnv(TVI_FLAG, '1')
    const adapter = new TappyRetrievalAdapter()
    const result = await adapter.query({ query: 'Sáp nhập Bình Định và Gia Lai' })

    expect(result.status).toBe('ok')
    expect(result.evidence.length).toBeGreaterThan(0)
    const ev = result.evidence[0]
    expect(ev.trustScore).toBeGreaterThanOrEqual(90)
    expect(ev.canonicalUrl).toContain('thuvienphapluat.vn')
    expect(ev.conflictStatus).toBe('clear')
  })

  it('fails open gracefully when query has no matching evidence', async () => {
    vi.stubEnv(TVI_FLAG, '1')
    const adapter = new TappyRetrievalAdapter()
    const result = await adapter.query({ query: 'Cụm từ ngẫu nhiên không có trong tri thức' })

    expect(result.status).toBe('insufficient_evidence')
    expect(result.evidence).toEqual([])
  })
})
