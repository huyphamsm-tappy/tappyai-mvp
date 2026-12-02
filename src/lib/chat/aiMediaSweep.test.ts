import { describe, it, expect } from 'vitest'
import type { SupabaseClient } from '@supabase/supabase-js'
import { sweepOrphanAiMedia } from './aiMediaSweep'

// A picture uploaded with POST /api/chat-media but never saved with a message (the reply failed, the tab was closed) stays in the private bucket. This sweep removes such objects once they are older
// than 48 hours AND no conversation of that person references them. It is DRY-RUN unless told otherwise, reads references with one containment query per candidate, and is bounded per run.
const U1 = '11111111-1111-4111-8111-111111111111'
const U2 = '22222222-2222-4222-8222-222222222222'
const NOW = new Date('2026-12-01T12:00:00Z')
const hoursAgo = (h: number) => new Date(NOW.getTime() - h * 3600_000).toISOString()

interface Obj { name: string; created_at: string }
function fake(opts: { users: Record<string, Obj[]>; referenced?: string[]; removeError?: string }) {
  const removed: string[] = []
  const asked: Array<{ user: string; path: string }> = []
  const db = {
    storage: {
      from: () => ({
        list: async (folder: string) => {
          if (folder === 'ai') return { data: Object.keys(opts.users).map(name => ({ name, id: null })), error: null }
          const user = folder.replace('ai/', '')
          return { data: (opts.users[user] ?? []).map(o => ({ ...o, id: 'x' })), error: null }
        },
        remove: async (paths: string[]) => { if (opts.removeError) return { data: null, error: { message: opts.removeError } }; removed.push(...paths); return { data: paths.map(name => ({ name })), error: null } },
      }),
    },
    from: () => {
      let user = ''
      let path = ''
      const q: Record<string, unknown> = {}
      q.select = () => q
      q.eq = (_c: string, v: string) => { user = v; return q }
      q.contains = (_c: string, v: Array<{ attachments: Array<{ path: string }> }>) => { path = v[0]!.attachments[0]!.path; asked.push({ user, path }); return q }
      q.limit = async () => ({ data: (opts.referenced ?? []).includes(path) ? [{ id: 'c1' }] : [], error: null })
      return q
    },
  } as unknown as SupabaseClient
  return { db, removed, asked }
}

describe('sweepOrphanAiMedia', () => {
  it('removes an object older than 48 h that no conversation references; keeps a referenced one and a recent one', async () => {
    const f = fake({
      users: { [U1]: [{ name: 'old-orphan.jpg', created_at: hoursAgo(72) }, { name: 'old-used.jpg', created_at: hoursAgo(100) }, { name: 'fresh.jpg', created_at: hoursAgo(2) }] },
      referenced: [`ai/${U1}/old-used.jpg`],
    })
    const r = await sweepOrphanAiMedia(f.db, { now: NOW, dryRun: false })
    expect(f.removed).toEqual([`ai/${U1}/old-orphan.jpg`])
    expect(r).toMatchObject({ checked: 2, orphans: 1, removed: 1, dryRun: false })
  })
  it('never even asks about a recent object (the reply may still be streaming)', async () => {
    const f = fake({ users: { [U1]: [{ name: 'fresh.jpg', created_at: hoursAgo(47) }] } })
    await sweepOrphanAiMedia(f.db, { now: NOW, dryRun: false })
    expect(f.asked).toEqual([])
    expect(f.removed).toEqual([])
  })
  it('DRY RUN removes nothing and still reports what it would remove', async () => {
    const f = fake({ users: { [U1]: [{ name: 'o.jpg', created_at: hoursAgo(72) }] } })
    const r = await sweepOrphanAiMedia(f.db, { now: NOW, dryRun: true })
    expect(f.removed).toEqual([])
    expect(r).toMatchObject({ orphans: 1, removed: 0, dryRun: true })
  })
  it('looks a reference up only among the OWNER\'s conversations (the folder\'s user), never across accounts', async () => {
    const f = fake({ users: { [U1]: [{ name: 'a.jpg', created_at: hoursAgo(72) }], [U2]: [{ name: 'b.jpg', created_at: hoursAgo(72) }] } })
    await sweepOrphanAiMedia(f.db, { now: NOW, dryRun: true })
    expect(f.asked).toEqual([{ user: U1, path: `ai/${U1}/a.jpg` }, { user: U2, path: `ai/${U2}/b.jpg` }])
  })
  it('a folder whose name is not a uuid is skipped (nothing is built from it)', async () => {
    const f = fake({ users: { 'not-a-uuid': [{ name: 'a.jpg', created_at: hoursAgo(72) }], [U1]: [] } })
    const r = await sweepOrphanAiMedia(f.db, { now: NOW, dryRun: false })
    expect(f.asked).toEqual([])
    expect(r.checked).toBe(0)
  })
  it('is bounded: at most maxObjects are checked in one run', async () => {
    const many = Array.from({ length: 20 }, (_, i) => ({ name: `o${i}.jpg`, created_at: hoursAgo(72) }))
    const f = fake({ users: { [U1]: many } })
    const r = await sweepOrphanAiMedia(f.db, { now: NOW, dryRun: true, maxObjects: 5 })
    expect(r.checked).toBe(5)
  })
  it('a storage failure on removal throws (the cron reports it) and an unreadable reference check removes NOTHING for that object', async () => {
    const bad = fake({ users: { [U1]: [{ name: 'o.jpg', created_at: hoursAgo(72) }] }, removeError: 'down' })
    await expect(sweepOrphanAiMedia(bad.db, { now: NOW, dryRun: false })).rejects.toThrow()
    const db = {
      storage: { from: () => ({ list: async (f: string) => (f === 'ai' ? { data: [{ name: U1, id: null }], error: null } : { data: [{ name: 'o.jpg', id: 'x', created_at: hoursAgo(72) }], error: null }), remove: async () => { throw new Error('must not be called') } }) },
      from: () => ({ select: () => ({ eq: () => ({ contains: () => ({ limit: async () => ({ data: null, error: { message: 'db down' } }) }) }) }) }),
    } as unknown as SupabaseClient
    const r = await sweepOrphanAiMedia(db, { now: NOW, dryRun: false })
    expect(r).toMatchObject({ orphans: 0, removed: 0, unreadable: 1 })
  })
})
