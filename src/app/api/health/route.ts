import { NextResponse } from 'next/server'
import { createAdminClient } from '@/lib/supabase/admin'

// GET /api/health — liveness + database-reachability probe for uptime monitors
// and load balancers. Cheap head-count against a tiny reference table. Returns
// 200 {status:"ok"} when the DB is reachable, 503 otherwise. No internal detail
// is exposed in the body (errors are logged server-side only).
export const dynamic = 'force-dynamic'

// 4/12/2026 (security audit): the probe is public and every call used to run a database query. The last answer is reused for a few seconds, so a flood costs one query per instance per window.
const CACHE_MS = 5_000
let last: { at: number; status: number; body: { status: string } } | null = null

export async function GET() {
  const now = Date.now()
  if (last && now - last.at < CACHE_MS) {
    return NextResponse.json(last.body, { status: last.status, headers: { 'Cache-Control': 'no-store' } })
  }
  try {
    const supabase = createAdminClient()
    const { error } = await supabase
      .from('music_providers')
      .select('id', { count: 'exact', head: true })

    if (error) {
      console.error('[health] DB check failed:', error.message)
      last = { at: now, status: 503, body: { status: 'degraded' } }
      return NextResponse.json(last.body, { status: 503, headers: { 'Cache-Control': 'no-store' } })
    }

    last = { at: now, status: 200, body: { status: 'ok' } }
    return NextResponse.json(last.body, { status: 200, headers: { 'Cache-Control': 'no-store' } })
  } catch (e) {
    console.error('[health] check failed:', e)
    last = { at: now, status: 503, body: { status: 'error' } }
    return NextResponse.json(last.body, { status: 503, headers: { 'Cache-Control': 'no-store' } })
  }
}
