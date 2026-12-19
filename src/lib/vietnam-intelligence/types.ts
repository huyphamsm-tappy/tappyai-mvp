/**
 * ── Tappy Vietnam Intelligence (TVI) Type Definitions ───────────────────────
 * Specification: TVI Architecture v1.0 (05 November 2026)
 */

export type TviVertical =
  | 'food'
  | 'shopping'
  | 'travel'
  | 'entertainment'
  | 'spa'
  | 'work'
  | 'family'
  | 'health'
  | 'politics'
  | 'society'

export type TviSourceType =
  | 'gov_portal'
  | 'official_gazette'
  | 'news_media'
  | 'tourism_portal'
  | 'merchant_api'
  | 'marketplace'
  | 'job_portal'
  | 'healthcare_authority'

export type TviConflictStatus = 'clear' | 'disputed' | 'unknown'

export interface TviGeography {
  id: string
  code: string
  name: string
  level: 'national' | 'province' | 'district' | 'commune'
  parentId?: string
  aliases: string[]
  validFrom: string
  validTo?: string
  lat?: number
  lng?: number
}

export interface TviSource {
  id: string
  name: string
  baseUrl: string
  sourceType: TviSourceType
  verticals: TviVertical[]
  authorityScore: number       // 0 - 1.0
  identityVerified: boolean
  enabled: boolean
  robotsPolicy: 'allow' | 'disallow' | 'custom'
  termsUrl?: string
}

export interface TviFact {
  id: string
  entityId: string
  predicate: string
  valueJson: Record<string, unknown>
  validFrom: string
  validTo?: string
  observedAt: string
  confidence: number
}

export interface TviEvidence {
  factId?: string
  documentId?: string
  title: string
  excerpt?: string
  canonicalUrl: string
  sourceName: string
  sourceType: string
  publishedAt?: string
  fetchedAt: string
  validFrom?: string
  validTo?: string
  trustScore: number           // 0 - 100
  freshnessScore: number       // 0 - 100
  geography?: string[]
  vertical?: TviVertical
  claimType?: string
  conflictStatus: TviConflictStatus
}

export interface TviQuery {
  query: string
  verticals?: TviVertical[]
  geography?: {
    provinceCode?: string
    communeCode?: string
    placeId?: string
    radiusKm?: number
  }
  asOf?: string
  freshnessMode?: 'cached' | 'prefer_fresh' | 'live'
  limit?: number
}

export interface TviResult {
  status: 'ok' | 'insufficient_evidence' | 'unavailable'
  evidence: TviEvidence[]
  generatedAt: string
  warnings?: string[]
}
