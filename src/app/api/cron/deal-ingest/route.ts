import { NextResponse } from 'next/server'
import { createAdminClient } from '@/lib/supabase/admin'
import { isAuthorizedCronRequest } from '@/lib/security/cronAuth'
import { accesstradeAllActiveProbe, accesstradeOffersProbeRequests, accesstradeOffersRequest, isAccesstradeOffersConfigured, type OfferProbeRequest } from '@/lib/ccp/tracking/accesstradeOffersApi'
import { DEAL_SOURCES, importedSlugPrefix, describeAnswer, describeProbeAnswer, rowsForSource, type DealRow, type DealSource } from '@/lib/deals/accesstradeOffers'

export const runtime = 'nodejs'
export const maxDuration = 60
export const dynamic = 'force-dynamic'

// GET /api/cron/deal-ingest — once a day (vercel.json): pulls the ACTIVE promotions of Lazada and Vexere from Accesstrade and keeps them as partner_deals rows
// (metadata.source = 'accesstrade'), which the Deals page, Android and iOS already read through GET /api/deals. Admin-written rows are never touched.
//
// Per partner: fetch -> keep valid offers (accesstradeOffers.ts) -> INSERT the new rows -> only then delete the previous importer rows of that partner. A failed fetch, or one
// with no valid offer, leaves what is on the page as it is (a partner is never emptied by a bad day). The rows expire by themselves (end_at, enforced by the table's RLS).
//
// Auth: CRON_SECRET (the same gate as every cron). The Accesstrade request (endpoint, token header, filters) is described by src/lib/ccp/tracking/accesstradeOffersApi.ts, which is
// the only place that knows the key; it is never logged and never returned here.

type Outcome = { partner: string; kept: number; written: number; skipped?: string }

// Accesstrade answered the second call of the first run (27/11/2026) with 429: the calls are spaced out and a 429 is retried once after a pause.
const PAUSE_MS = process.env.NODE_ENV === 'test' ? 0 : 2500
const pause = (ms: number) => (ms > 0 ? new Promise<void>(r => setTimeout(r, ms)) : Promise.resolve())

type Fetched = { json: unknown } | { status: number | null }

async function fetchOffers(src: DealSource): Promise<Fetched> {
  const req = accesstradeOffersRequest(src.partnerId)
  if (!req) return { status: null }
  let status: number | null = null
  for (let attempt = 0; attempt < 2; attempt++) {
    const res = await fetch(req.url, { headers: req.headers, cache: 'no-store', signal: AbortSignal.timeout(20_000) })
    if (res.ok) return { json: await res.json() }
    status = res.status
    console.warn(JSON.stringify({ type: 'tappyai_deal_ingest', partner: src.partnerId, status: res.status, attempt }))
    if (res.status !== 429) return { status }
    await pause(PAUSE_MS * 2)
  }
  return { status }
}

// The Vercel log of this cron lives about an hour, so what a run saw is also kept in cron_diagnostics (service role only; counts, key names and host names, never the key,
// a code or a full link). Best effort: a missing table or a failed write never touches the import. Rows older than 30 days are removed.
async function recordDiagnostic(admin: ReturnType<typeof createAdminClient>, partner: string, kind: string, detail: unknown) {
  try {
    await admin.from('cron_diagnostics').insert({ job: 'deal-ingest', partner, kind, detail })
    await admin.from('cron_diagnostics').delete().lt('created_at', new Date(Date.now() - 30 * 24 * 3600 * 1000).toISOString())
  } catch (e) {
    console.warn('[deal-ingest] diagnostics not stored:', e instanceof Error ? e.message : e)
  }
}

// DIAGNOSTICS ONLY (28/11/2026: both merchants answered with `data` and no offer, and the log did not say which filter was the cause). After an EMPTY answer the importer's request is
// repeated with one filter changed (accesstradeOffersProbeRequests) and, once per run, without any merchant filter; what each variant returned is kept in cron_diagnostics as counts,
// the shape of `data` and merchant / domain names. A probe answer is never turned into a row, never written to partner_deals, and a failed probe never touches the import.
const PROBE_BUDGET_MS = 35_000 // the route may run 60 s: probes stop before that

async function sendProbes(probes: OfferProbeRequest[], startedAt: number): Promise<Array<Record<string, unknown>>> {
  const variants: Array<Record<string, unknown>> = []
  for (const p of probes) {
    if (Date.now() - startedAt > PROBE_BUDGET_MS) { variants.push({ variant: p.label, skipped: 'time_budget' }); continue }
    await pause(PAUSE_MS)
    try {
      const res = await fetch(p.url, { headers: p.headers, cache: 'no-store', signal: AbortSignal.timeout(20_000) })
      if (!res.ok) { variants.push({ variant: p.label, http: res.status }); continue }
      variants.push({ variant: p.label, http: res.status, ...describeProbeAnswer(await res.json().catch(() => null)) })
    } catch (e) {
      variants.push({ variant: p.label, error: e instanceof Error ? e.name : 'error' })
    }
  }
  return variants
}

export async function GET(req: Request) {
  if (!isAuthorizedCronRequest(req)) return NextResponse.json({ error: 'unauthorized' }, { status: 401 })
  if (!isAccesstradeOffersConfigured()) return NextResponse.json({ ok: false, reason: 'no_key' }, { status: 503 })

  const admin = createAdminClient()
  const now = new Date()
  const startedAt = Date.now()
  const outcomes: Outcome[] = []
  let anyEmptyAnswer = false

  for (const src of DEAL_SOURCES) {
    const out: Outcome = { partner: src.partnerId, kept: 0, written: 0 }
    if (src !== DEAL_SOURCES[0]) await pause(PAUSE_MS)
    try {
      const fetched = await fetchOffers(src)
      if (!('json' in fetched)) {
        await recordDiagnostic(admin, src.partnerId, 'fetch_failed', { status: fetched.status })
        out.skipped = 'fetch_failed'; outcomes.push(out); continue
      }
      const json = fetched.json
      const rows: DealRow[] = rowsForSource(json, src, now)
      out.kept = rows.length
      if (rows.length === 0) {
        // The answer held nothing we may show: say what it looked like (counts by reason, key names, hosts; no key, no codes) so the next fix is not a guess.
        const answer = describeAnswer(json, src, now)
        console.warn(JSON.stringify({ type: 'tappyai_deal_ingest_empty', partner: src.partnerId, answer }))
        await recordDiagnostic(admin, src.partnerId, 'no_valid_offers', answer)
        if (answer.offers === 0) {
          anyEmptyAnswer = true
          await recordDiagnostic(admin, src.partnerId, 'empty_probe', { variants: await sendProbes(accesstradeOffersProbeRequests(src.partnerId), startedAt) })
        }
        out.skipped = 'no_valid_offers'; outcomes.push(out); continue
      }

      // the importer's previous rows of this partner (their slugs are `<partner>-at-<offer id>`, never the admin-managed bare slug), read BEFORE writing so only they are removed afterwards
      const { data: old } = await admin.from('partner_deals').select('id, partner_slug').like('partner_slug', `${importedSlugPrefix(src.partnerId)}%`).eq('metadata->>source', 'accesstrade')
      // UPSERT on the unique slug: today's offer that is already on the page is updated in place, a new one is added; a plain insert fails on the second run of the same offer
      const { data: inserted, error } = await admin.from('partner_deals').upsert(rows, { onConflict: 'partner_slug' }).select('id')
      if (error) { console.error('[deal-ingest] insert:', error.message); out.skipped = 'insert_failed'; outcomes.push(out); continue }
      out.written = inserted?.length ?? 0
      const written = new Set(rows.map(r => r.partner_slug))
      const oldIds = ((old ?? []) as Array<{ id: string; partner_slug: string }>).filter(r => !written.has(r.partner_slug)).map(r => r.id)
      if (oldIds.length) await admin.from('partner_deals').delete().in('id', oldIds)
    } catch (e) {
      console.error('[deal-ingest]', src.partnerId, e instanceof Error ? e.message : e)
      out.skipped = 'error'
    }
    outcomes.push(out)
  }

  if (anyEmptyAnswer) {
    const allActive = accesstradeAllActiveProbe()
    if (allActive) await recordDiagnostic(admin, 'all', 'empty_probe', { variants: await sendProbes([allActive], startedAt) })
  }

  console.log(JSON.stringify({ type: 'tappyai_deal_ingest_done', outcomes }))
  return NextResponse.json({ ok: true, outcomes })
}
