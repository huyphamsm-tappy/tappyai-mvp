import { NextResponse } from 'next/server'
import { createAdminClient } from '@/lib/supabase/admin'
import { isAuthorizedCronRequest } from '@/lib/security/cronAuth'
import { sweepOrphanAiMedia } from '@/lib/chat/aiMediaSweep'

export const runtime = 'nodejs'
export const maxDuration = 60

// chat-media-orphans cron (1/12/2026): removes the pictures of chats with Tappy that were uploaded (POST /api/chat-media) and never saved with a message, once they are older than 48 hours and no
// conversation of their owner references them (lib/chat/aiMediaSweep.ts). Cron secret required. DRY RUN unless CHAT_MEDIA_SWEEP_DELETE is exactly "true": the first nights only report counts.
// Counts only are logged, never a path or a user id.
export async function GET(req: Request) {
  if (!isAuthorizedCronRequest(req)) return NextResponse.json({ error: 'Unauthorized' }, { status: 401 })
  const dryRun = process.env.CHAT_MEDIA_SWEEP_DELETE !== 'true'
  try {
    const r = await sweepOrphanAiMedia(createAdminClient(), { dryRun })
    console.log(JSON.stringify({ type: 'tappyai_cron', job: 'chat-media-orphans', ...r }))
    return NextResponse.json({ ok: true, ...r })
  } catch (e) {
    console.error('[chat-media-orphans]', e instanceof Error ? e.message : 'failed')
    return NextResponse.json({ ok: false, error: 'sweep_failed' }, { status: 500 })
  }
}
