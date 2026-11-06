/**
 * ── TVI Configuration & Feature Flags ─────────────────────────────────────────
 */

export const TVI_FLAG = 'TVI_ENABLED'
export const TVI_TIMEOUT_MS = 1500

export interface TviConfig {
  enabled: boolean
  timeoutMs: number
  maxEvidencePerQuery: number
  minTrustScore: number
}

export function isTviEnabled(env: Record<string, string | undefined> = process.env): boolean {
  return env[TVI_FLAG] === '1'
}

export function getTviConfig(env: Record<string, string | undefined> = process.env): TviConfig {
  return {
    enabled: isTviEnabled(env),
    timeoutMs: Number(env.TVI_TIMEOUT_MS) || TVI_TIMEOUT_MS,
    maxEvidencePerQuery: 8,
    minTrustScore: 60,
  }
}
