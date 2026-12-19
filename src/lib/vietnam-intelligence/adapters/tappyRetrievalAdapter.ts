/**
 * ── Tappy Retrieval Adapter ───────────────────────────────────────────────────
 *
 * Exposes a minimal, fail-open retrieval adapter to TappyAI.
 * When TVI is disabled or errors, it returns 'unavailable' within <= 1500ms
 * without affecting Tappy's core execution flow.
 */

import { isTviEnabled, getTviConfig } from '../config'
import type { TviQuery, TviResult, TviEvidence } from '../types'

export class TappyRetrievalAdapter {
  private static instance: TappyRetrievalAdapter

  public static getInstance(): TappyRetrievalAdapter {
    if (!TappyRetrievalAdapter.instance) {
      TappyRetrievalAdapter.instance = new TappyRetrievalAdapter()
    }
    return TappyRetrievalAdapter.instance
  }

  /**
   * Primary query method for Tappy agent tools.
   * Completely fail-open: any error or timeout falls back gracefully.
   */
  public async query(input: TviQuery): Promise<TviResult> {
    const config = getTviConfig()

    // 1. Feature Flag Check
    if (!config.enabled) {
      return {
        status: 'unavailable',
        evidence: [],
        generatedAt: new Date().toISOString(),
        warnings: ['TVI feature flag is OFF'],
      }
    }

    // 2. Query execution with timeout guard
    try {
      const abortController = new AbortController()
      const timeoutId = setTimeout(() => abortController.abort(), config.timeoutMs)

      const result = await Promise.race([
        this.executeInternalQuery(input, abortController.signal),
        new Promise<never>((_, reject) => {
          abortController.signal.addEventListener('abort', () => reject(new Error('TVI query timeout')))
        }),
      ])

      clearTimeout(timeoutId)
      return result
    } catch (error) {
      // Fail-open: Never throw to Tappy's turn loop
      return {
        status: 'unavailable',
        evidence: [],
        generatedAt: new Date().toISOString(),
        warnings: [error instanceof Error ? error.message : 'Unknown TVI error'],
      }
    }
  }

  private async executeInternalQuery(input: TviQuery, _signal: AbortSignal): Promise<TviResult> {
    // P1 baseline mock/fixture resolver before storage is populated
    // Will be wired to Supabase repository in P2-P4
    const mockEvidence: TviEvidence[] = []

    if (input.query.toLowerCase().includes('binh dinh') || input.query.toLowerCase().includes('gia lai')) {
      mockEvidence.push({
        title: 'Nghị quyết số 202/2025/QH15 về sắp xếp đơn vị hành chính cấp tỉnh',
        excerpt: 'Sáp nhập toàn bộ diện tích và dân số tỉnh Bình Định và tỉnh Gia Lai thành một đơn vị hành chính mới.',
        canonicalUrl: 'https://thuvienphapluat.vn/hoi-dap-phap-luat/thanh-pho-quy-nhon-tinh-binh-dinh-doi-thanh-gi-sau-sap-nhap-tinh-2025-138064817.html',
        sourceName: 'Thư Viện Pháp Luật & Quốc Hội',
        sourceType: 'gov_portal',
        publishedAt: '2025-06-15T00:00:00Z',
        fetchedAt: new Date().toISOString(),
        validFrom: '2025-07-01T00:00:00Z',
        trustScore: 98,
        freshnessScore: 95,
        geography: ['Bình Định', 'Gia Lai', 'Quy Nhơn'],
        vertical: 'politics',
        claimType: 'administrative_merger',
        conflictStatus: 'clear',
      })
    }

    if (mockEvidence.length === 0) {
      return {
        status: 'insufficient_evidence',
        evidence: [],
        generatedAt: new Date().toISOString(),
      }
    }

    return {
      status: 'ok',
      evidence: mockEvidence,
      generatedAt: new Date().toISOString(),
    }
  }
}

export const tviAdapter = TappyRetrievalAdapter.getInstance()
