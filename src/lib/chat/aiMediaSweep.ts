import type { SupabaseClient } from '@supabase/supabase-js'
import { CHAT_MEDIA_BUCKET } from '@/lib/messaging/media'

// Orphan clean-up for the pictures of chats WITH TAPPY (owner 1/12/2026). POST /api/chat-media stores a picture under "ai/<user>/<file>" BEFORE the conversation that will reference it is saved; if the
// reply fails or the tab closes, the object stays with no message pointing at it. Rules, all deliberate:
//   · only objects OLDER than 48 hours are candidates (a reply may be streaming; a retry may reuse the upload);
//   · a candidate is an orphan only when NO conversation of THAT person references its path (one jsonb containment query on the owner's own rows);
//   · a reference check that fails removes nothing for that object;
//   · DRY RUN is the default: it reports what it would remove and removes nothing until the cron is told (CHAT_MEDIA_SWEEP_DELETE=true);
//   · bounded per run (objects checked, objects per folder, folders), so a big bucket is walked over several nights.
// The id of a folder goes into a path only when it is exactly a uuid.
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export const ORPHAN_MIN_AGE_MS = 48 * 3600 * 1000
const FOLDER_PAGE = 100
const OBJECTS_PER_FOLDER = 100
const REMOVE_CHUNK = 100
/** How many nights one full rotation of the listings takes (windows of FOLDER_PAGE folders / OBJECTS_PER_FOLDER objects). */
const WINDOWS = 50

export interface SweepResult { checked: number; orphans: number; removed: number; unreadable: number; dryRun: boolean }

export async function sweepOrphanAiMedia(
  db: SupabaseClient,
  opts: { now?: Date; dryRun?: boolean; maxObjects?: number } = {},
): Promise<SweepResult> {
  const now = opts.now ?? new Date()
  const dryRun = opts.dryRun ?? true
  const maxObjects = opts.maxObjects ?? 300
  const bucket = db.storage.from(CHAT_MEDIA_BUCKET)
  const result: SweepResult = { checked: 0, orphans: 0, removed: 0, unreadable: 0, dryRun }

  // Each night looks at a DIFFERENT window of a listing (2/12/2026: it always read the first 100 folders and the first 100 objects of each, so anything past them was never reached and a first window of
  // referenced pictures hid every newer orphan). The window is the day number modulo WINDOWS; a window past the end of a listing is empty and the night falls back to the first one.
  const day = Math.floor(now.getTime() / 86_400_000)
  const listWindow = async (path: string, limit: number) => {
    const offset = (day % WINDOWS) * limit
    const first = await bucket.list(path, { limit, offset })
    if (first.error || offset === 0 || (first.data?.length ?? 0) > 0) return first
    return bucket.list(path, { limit, offset: 0 })
  }

  const { data: folders, error: foldersError } = await listWindow('ai', FOLDER_PAGE)
  if (foldersError) throw new Error('ai media sweep: list failed')
  const orphans: string[] = []

  for (const folder of folders ?? []) {
    if (result.checked >= maxObjects) break
    if (!UUID.test(folder.name)) continue
    const userId = folder.name
    const { data: objects, error } = await listWindow(`ai/${userId}`, OBJECTS_PER_FOLDER)
    if (error) throw new Error('ai media sweep: list failed')
    for (const o of objects ?? []) {
      if (result.checked >= maxObjects) break
      const created = Date.parse((o as { created_at?: string }).created_at ?? '')
      if (!o.name || !Number.isFinite(created) || now.getTime() - created < ORPHAN_MIN_AGE_MS) continue
      const path = `ai/${userId}/${o.name}`
      result.checked++
      const { data, error: refError } = await db.from('conversations').select('id').eq('user_id', userId).contains('messages', [{ attachments: [{ path }] }]).limit(1)
      if (refError) { result.unreadable++; continue }
      if (!data || data.length === 0) { result.orphans++; orphans.push(path) }
    }
  }

  if (!dryRun) {
    for (let i = 0; i < orphans.length; i += REMOVE_CHUNK) {
      const { data, error } = await bucket.remove(orphans.slice(i, i + REMOVE_CHUNK))
      if (error) throw new Error('ai media sweep: removal failed')
      result.removed += data?.length ?? 0
    }
  }
  return result
}
