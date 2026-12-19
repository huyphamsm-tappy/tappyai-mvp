import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'

// The moderation desk's routes (owner 01/10): flag off = 404; the permission follows the outcome; a report is never a verdict;
// the ledger is written once; the right effect happens through the existing helpers; the person is told; a reporter is never named.

const h = vi.hoisted(() => ({
  requirePermission: vi.fn(),
  requireAdminIdentity: vi.fn(),
  guard: vi.fn(),
  suspendUser: vi.fn(),
  banUser: vi.fn(),
  unsuspendUser: vi.fn(),
  unbanUser: vi.fn(),
  revoke: vi.fn(),
  emit: vi.fn(),
  audit: vi.fn(),
  target: null as Record<string, unknown> | null,
  strikes: [] as unknown[],
  queueItem: null as Record<string, unknown> | null,
  ledgerError: null as null | { code: string },
  ops: [] as Array<{ table: string; op: string; value?: unknown }>,
  prevDecision: { id: 'dec-prev' } as { id: string } | null,
  decision: null as Record<string, unknown> | null,
  appeal: null as Record<string, unknown> | null,
  ledgerInserted: false,
  siblings: [] as Array<{ id: string }>,
  siblingError: null as null | { message: string },
  // reviews: the state the hide reads, how many conditional updates match (one entry per attempt; the last repeats), errors
  reviewState: 'PUBLISHED' as string | null,
  reviewMatches: [1] as number[],
  reviewsError: null as null | { message: string },
  provError: null as null | { message: string },
  actionRows: [] as Array<Record<string, unknown>>, // hide_content records written so far (persist across attempts)
  standing: [] as Array<{ id: string }>,           // other decisions on the same post (removal / restriction / lock)
  reversedAppeals: [] as Array<{ decision_id: string }>,
  otherHolds: [] as Array<{ id: string }>,         // other reports on the same post that are on hold
  autoHolds: [] as Array<{ id: string }>,          // other reports of the same post carrying the system auto-hold mark (metadata.auto_hold)
  commentHiddenBy: undefined as string | null | undefined, // review_comments.hidden_by of the reported comment
  heldReadError: null as null | { message: string },
  neqs: [] as Array<[string, string, unknown]>,     // .neq(col, value) filters seen, per table
}))

vi.mock('@/lib/admin/rbac', async (orig) => ({ ...((await orig()) as Record<string, unknown>), isSameOrigin: () => true }))
vi.mock('@/lib/admin/permissions', async (orig) => ({ ...((await orig()) as Record<string, unknown>), requirePermission: h.requirePermission, requireAdminIdentity: h.requireAdminIdentity }))
vi.mock('@/lib/security/distributedRateLimit', () => ({ distributedRateLimit: async () => ({ ok: true }) }))
vi.mock('@/lib/admin/audit', () => ({ writeAuditLog: h.audit }))
vi.mock('@/lib/admin/users/identity', () => ({ guardMutationTarget: h.guard }))
vi.mock('@/lib/admin/users/accountStatusAdmin', () => ({ suspendUser: h.suspendUser, banUser: h.banUser, unsuspendUser: h.unsuspendUser, unbanUser: h.unbanUser, suspensionExpiry: (hours: number) => `in-${hours}h` }))
vi.mock('@/lib/admin/sessions/revokeSessions', () => ({ revokeAllSessions: h.revoke, revocationSucceeded: () => true }))
vi.mock('@/lib/notifications/emit', () => ({ emitNotification: h.emit }))
vi.mock('@/lib/safety/moderationDecisions', async (orig) => ({
  ...((await orig()) as Record<string, unknown>),
  resolveTarget: async () => h.target,
  activeStrikes: async () => h.strikes,
}))
vi.mock('@/lib/supabase/admin', () => ({
  createAdminClient: () => ({
    from: (table: string) => {
      const b: Record<string, unknown> = {}
      let autoLookup = false
      b.contains = () => { autoLookup = true; return b }
      const chain = () => b
      b.select = chain; b.eq = chain; b.in = chain; b.neq = chain; b.filter = chain; b.order = chain; b.limit = chain
      b.neq = (col: string, v: unknown) => { h.neqs.push([table, col, v]); return b }
      b.maybeSingle = async () => {
        if (table === 'moderation_queue') return { data: h.queueItem, error: null }
        if (table === 'moderation_decisions') return { data: h.ledgerInserted ? { id: 'dec-new' } : h.decision ?? h.prevDecision, error: null }
        if (table === 'moderation_appeals') return { data: h.appeal, error: null }
        if (table === 'reviews') return { data: { publication_state: h.reviewState }, error: null }
        if (table === 'review_comments') return { data: h.commentHiddenBy === undefined ? null : { hidden_by: h.commentHiddenBy }, error: null }
        return { data: null, error: null }
      }
      b.then = (res: (v: unknown) => unknown) => Promise.resolve({
        data: table === 'moderation_actions' ? h.actionRows : table === 'moderation_decisions' ? h.standing : table === 'moderation_appeals' ? h.reversedAppeals : table === 'moderation_queue' ? (autoLookup ? h.autoHolds : h.otherHolds) : null,
        error: (table === 'moderation_decisions' || table === 'moderation_queue') ? h.heldReadError : null,
      }).then(res)
      b.insert = (value: unknown) => {
        h.ops.push({ table, op: 'insert', value })
        const done = { data: null, error: table === 'moderation_decisions' ? h.ledgerError : table === 'moderation_actions' && (value as { action?: string }).action === 'hide_content' ? h.provError : null }
        if (table === 'moderation_decisions' && !h.ledgerError) h.ledgerInserted = true
        if (table === 'moderation_actions' && (value as { action?: string }).action === 'hide_content' && !h.provError) h.actionRows.push(value as Record<string, unknown>)
        return Object.assign(Promise.resolve(done), { select: () => ({ maybeSingle: async () => ({ data: h.ledgerError ? null : { id: 'dec-new' }, error: h.ledgerError }) }) })
      }
      b.update = (value: unknown) => {
        h.ops.push({ table, op: 'update', value })
        // item update: .eq(id) awaited; sibling update: .eq().eq().in().neq().select() awaited (the deduplication, returns the closed ids)
        const c = Object.assign(Promise.resolve({ data: null, error: null }), {} as Record<string, unknown>)
        const self = () => c
        c.eq = self; c.in = self; c.neq = self; c.is = self
        c.select = () => {
          if (table === 'reviews') {
            const n = h.reviewMatches.length > 1 ? (h.reviewMatches.shift() as number) : h.reviewMatches[0]
            if (!h.reviewsError && n > 0) h.reviewState = (value as { publication_state: string }).publication_state
            return Promise.resolve({ data: h.reviewsError ? null : Array.from({ length: n }, () => ({ id: 'rv' })), error: h.reviewsError })
          }
          return Promise.resolve({ data: h.siblings, error: h.siblingError })
        }
        return c
      }
      b.delete = () => { h.ops.push({ table, op: 'delete' }); return { eq: () => Promise.resolve({ data: null, error: null }) } }
      return b
    },
  }),
}))

import { PERMISSIONS } from '@/lib/admin/permissions/registry'
import { POST as DECIDE } from './[id]/decide/route'
import { POST as LEGACY_RESOLVE } from './[id]/resolve/route'
import { GET as DESK } from './desk/route'
import { POST as APPEAL_CREATE } from './appeals/route'
import { POST as APPEAL_RESOLVE } from './appeals/[id]/resolve/route'

const hh = h
const ACTOR = '22222222-2222-4222-8222-222222222222'
const QID = '33333333-3333-4333-8333-333333333333'
const SUBJECT = '44444444-4444-4444-8444-444444444444'
const TARGET = '55555555-5555-4555-8555-555555555555'
const REASON = 'Confirmed after reading the thread'

const decide = (body: unknown) => DECIDE(new Request(`https://www.tappyai.com/api/admin/moderation/${QID}/decide`, { method: 'POST', body: JSON.stringify(body) }), { params: Promise.resolve({ id: QID }) })
const target = (over: Record<string, unknown> = {}) => ({ kind: 'comment', subjectId: SUBJECT, feature: 'comment', exists: true, context: { summary: 'x', body: 'bad words', reviewId: 'rv1', createdAt: '2026-10-01T00:00:00Z', parentCommentId: null }, ...over })

describe('moderation desk routes', () => {
  const prev = process.env.MODERATION_ADMIN_ENABLED
  beforeEach(() => {
    process.env.MODERATION_ADMIN_ENABLED = 'true'
    for (const f of [h.requirePermission, h.requireAdminIdentity, h.guard, h.suspendUser, h.banUser, h.unsuspendUser, h.unbanUser, h.revoke, h.emit, h.audit]) f.mockReset()
    h.requireAdminIdentity.mockResolvedValue({ user: { id: ACTOR, email: 'mod@tappyai.com' }, actor: { userId: ACTOR, isOwner: false, roles: ['admin'], capabilities: [] } })
    h.requirePermission.mockResolvedValue({})
    h.guard.mockResolvedValue(null)
    h.revoke.mockResolvedValue({ revoked: 2 })
    h.emit.mockResolvedValue({ id: 'n1' })
    h.target = target(); h.strikes = []; h.ledgerError = null; h.ops = []; h.decision = null; h.appeal = null; hh.ledgerInserted = false; h.siblings = []; h.siblingError = null
    h.queueItem = { id: QID, status: 'pending', target_type: 'comment', target_id: TARGET }
    h.reviewState = 'PUBLISHED'; h.reviewMatches = [1]; h.reviewsError = null; h.provError = null; h.actionRows = []; h.standing = []; h.reversedAppeals = []; h.otherHolds = []; h.autoHolds = []; h.commentHiddenBy = undefined; h.heldReadError = null; h.neqs = []
  })
  afterEach(() => { if (prev === undefined) delete process.env.MODERATION_ADMIN_ENABLED; else process.env.MODERATION_ADMIN_ENABLED = prev })

  const ledger = () => h.ops.find((o) => o.table === 'moderation_decisions' && o.op === 'insert')?.value as Record<string, unknown> | undefined
  const queueUpdate = () => h.ops.find((o) => o.table === 'moderation_queue' && o.op === 'update')?.value as Record<string, unknown> | undefined

  it('flag OFF (the default): every desk route answers 404 with an empty body and touches nothing', async () => {
    delete process.env.MODERATION_ADMIN_ENABLED
    const r1 = await decide({ outcome: 'no_violation', reason: REASON })
    const r2 = await DESK(new Request('https://www.tappyai.com/api/admin/moderation/desk'))
    const r3 = await APPEAL_CREATE(new Request('https://www.tappyai.com/x', { method: 'POST', body: '{}' }))
    const r4 = await APPEAL_RESOLVE(new Request('https://www.tappyai.com/x', { method: 'POST', body: '{}' }), { params: Promise.resolve({ id: QID }) })
    for (const r of [r1, r2, r3, r4]) { expect(r.status).toBe(404); expect(await r.text()).toBe('') }
    expect(h.requireAdminIdentity).not.toHaveBeenCalled()
    expect(h.ops).toEqual([])
  })

  it('the permission follows the outcome — a moderator keeps dismiss/hide, suspend/ban/delete stay separate', async () => {
    const asked = async (body: Record<string, unknown>, tgt = target()) => {
      h.requirePermission.mockClear(); h.target = tgt; h.ops = []; hh.ledgerInserted = false
      await decide({ reason: REASON, ...body })
      return h.requirePermission.mock.calls.map((c) => c[1]).filter((p) => p !== PERMISSIONS.MODERATION_QUEUE_READ)
    }
    expect(await asked({ outcome: 'no_violation' })).toEqual([PERMISSIONS.MODERATION_REPORT_DISMISS])
    expect(await asked({ outcome: 'warning', rule_group: 'spam' })).toEqual([PERMISSIONS.MODERATION_CONTENT_HIDE])
    expect(await asked({ outcome: 'remove_comment', rule_group: 'harassment' })).toEqual([PERMISSIONS.MODERATION_CONTENT_DELETE]) // a comment is deleted
    expect(await asked({ outcome: 'remove_post', rule_group: 'harassment' }, target({ kind: 'review', feature: 'post' }))).toEqual([PERMISSIONS.MODERATION_CONTENT_HIDE]) // a post is only hidden
    expect(await asked({ outcome: 'restrict', rule_group: 'spam', restrict_days: 7 })).toEqual([PERMISSIONS.USERS_SUSPEND])
    expect(await asked({ outcome: 'ban', rule_group: 'child_safety' })).toEqual([PERMISSIONS.USERS_BAN])
  })

  it('no violation: closes the item as dismissed, writes NO ledger row, sanctions and notifies nobody', async () => {
    const r = await decide({ outcome: 'no_violation', reason: REASON })
    expect(r.status).toBe(200)
    expect(ledger()).toBeUndefined()
    expect(queueUpdate()).toMatchObject({ status: 'dismissed' })
    expect(h.suspendUser).not.toHaveBeenCalled(); expect(h.banUser).not.toHaveBeenCalled(); expect(h.emit).not.toHaveBeenCalled()
  })

  describe('dismissing a held report (no_violation) never republishes a post that moderation still keeps hidden', () => {
    const heldPost = () => { h.target = target({ kind: 'review', feature: 'post' }); h.queueItem = { id: QID, status: 'in_review', target_type: 'review', target_id: TARGET } }
    const restores = () => h.ops.filter((o) => o.table === 'reviews' && o.op === 'update').map((o) => o.value)

    it('nothing else keeps it hidden: the held post comes back, as before', async () => {
      heldPost()
      const r = await decide({ outcome: 'no_violation', reason: REASON })
      expect(r.status).toBe(200)
      expect(restores()).toEqual([{ publication_state: 'PUBLISHED' }])
      expect((await r.json()).data.post_kept_hidden).toBeUndefined()
      expect(h.neqs).toContainEqual(['moderation_queue', 'id', QID]) // this report's own hold is not "another" hold
    })

    it('another decision on the same post still stands (a lock, a restriction, a removal): the post STAYS hidden; the report is still dismissed', async () => {
      heldPost(); h.standing = [{ id: 'dec-ban' }]
      const r = await decide({ outcome: 'no_violation', reason: REASON })
      expect(r.status).toBe(200)
      expect(restores()).toEqual([])
      expect((await r.json()).data.post_kept_hidden).toBe(true)
      expect(queueUpdate()).toMatchObject({ status: 'dismissed' })
    })

    it('that other decision was reversed on appeal: it no longer keeps the post hidden', async () => {
      heldPost(); h.standing = [{ id: 'dec-ban' }]; h.reversedAppeals = [{ decision_id: 'dec-ban' }]
      expect((await decide({ outcome: 'no_violation', reason: REASON })).status).toBe(200)
      expect(restores()).toEqual([{ publication_state: 'PUBLISHED' }])
    })

    it('another report on the same post is still on hold: the post STAYS hidden', async () => {
      heldPost(); h.otherHolds = [{ id: 'other-held-report' }]
      const r = await decide({ outcome: 'no_violation', reason: REASON })
      expect(restores()).toEqual([])
      expect((await r.json()).data.post_kept_hidden).toBe(true)
    })

    it('if that check cannot be read: 500, the post and the report are left exactly as they were', async () => {
      heldPost(); h.heldReadError = { message: 'boom' }
      expect((await decide({ outcome: 'no_violation', reason: REASON })).status).toBe(500)
      expect(restores()).toEqual([]); expect(queueUpdate()).toBeUndefined()
    })

    it('21/11/2026 auto-hold: the system held the post on ANOTHER report; a "no violation" verdict on this pending report lifts it and closes that hold', async () => {
      h.target = target({ kind: 'review', feature: 'post' }); h.queueItem = { id: QID, status: 'pending', target_type: 'review', target_id: TARGET }; h.autoHolds = [{ id: 'auto-held-report' }]
      const r = await decide({ outcome: 'no_violation', reason: REASON })
      expect(r.status).toBe(200)
      expect(restores()).toEqual([{ publication_state: 'PUBLISHED' }])
      const closed = h.ops.filter((o) => o.table === 'moderation_queue' && o.op === 'update').map((o) => o.value as Record<string, unknown>)
      expect(closed.some((v) => v.status === 'dismissed' && String(v.resolution).includes(QID))).toBe(true)
    })

    it('21/11/2026 auto-hold, but another decision on the post still stands: the hold row is closed, the post STAYS hidden', async () => {
      h.target = target({ kind: 'review', feature: 'post' }); h.queueItem = { id: QID, status: 'pending', target_type: 'review', target_id: TARGET }; h.autoHolds = [{ id: 'auto-held-report' }]; h.standing = [{ id: 'dec-ban' }]
      const r = await decide({ outcome: 'no_violation', reason: REASON })
      expect(restores()).toEqual([])
      expect((await r.json()).data.post_kept_hidden).toBe(true)
    })

    it('21/11/2026: a COMMENT the system hid after several reports comes back on a "no violation" verdict; the owner\'s own hide, or a visible comment, is not touched', async () => {
      const commentUpdates = () => h.ops.filter((o) => o.table === 'review_comments' && o.op === 'update').map((o) => o.value)
      h.queueItem = { id: QID, status: 'in_review', target_type: 'comment', target_id: TARGET }
      h.commentHiddenBy = 'auto'
      expect((await decide({ outcome: 'no_violation', reason: REASON })).status).toBe(200)
      expect(commentUpdates()).toEqual([{ hidden_at: null, hidden_by: null }])
      h.ops = []; h.commentHiddenBy = 'owner'
      await decide({ outcome: 'no_violation', reason: REASON })
      expect(commentUpdates()).toEqual([])
      h.ops = []; h.commentHiddenBy = null
      await decide({ outcome: 'no_violation', reason: REASON })
      expect(commentUpdates()).toEqual([])
    })

    it('a report that was NOT on hold never touches the post', async () => {
      h.target = target({ kind: 'review', feature: 'post' }); h.queueItem = { id: QID, status: 'pending', target_type: 'review', target_id: TARGET }
      expect((await decide({ outcome: 'no_violation', reason: REASON })).status).toBe(200)
      expect(restores()).toEqual([])
    })
  })

  it('hold hides a POST only, keeps the item open (in_review), no ledger row, no notice', async () => {
    h.target = target({ kind: 'review', feature: 'post' }); h.queueItem = { ...(h.queueItem as object), target_type: 'review' }
    const r = await decide({ outcome: 'hold', reason: REASON })
    expect(r.status).toBe(200)
    expect(h.ops.find((o) => o.table === 'reviews')?.value).toEqual({ publication_state: 'RESTRICTED' })
    expect(queueUpdate()).toMatchObject({ status: 'in_review' })
    expect(ledger()).toBeUndefined(); expect(h.emit).not.toHaveBeenCalled()
    h.target = target() // a comment cannot be held
    expect((await decide({ outcome: 'hold', reason: REASON })).status).toBe(422)
  })

  it('a warning is on the ledger with NO strike and no effect on the account; the person is notified (rule, penalty, appeal) without the reporter or the text', async () => {
    const r = await decide({ outcome: 'warning', rule_group: 'spam', reason: REASON })
    expect(r.status).toBe(200)
    expect(ledger()).toMatchObject({ outcome: 'warning', strike: false, strike_expires_at: null, rule_group: 'spam', feature: 'comment', subject_user_id: SUBJECT, reviewer_id: ACTOR })
    expect(h.suspendUser).not.toHaveBeenCalled(); expect(h.banUser).not.toHaveBeenCalled()
    const note = h.emit.mock.calls[0][0] as { userId: string; body: string; title: string }
    expect(note.userId).toBe(SUBJECT)
    expect(note.body).toContain('Spam'); expect(note.body).toContain('support@tappyai.com'); expect(note.body).not.toContain('bad words'); expect(note.body).not.toContain(REASON)
  })

  it('remove a comment: snapshot kept for an appeal, the comment deleted, a strike that expires', async () => {
    expect((await decide({ outcome: 'remove_post', rule_group: 'harassment', reason: REASON })).status).toBe(422) // the kind must match the target
    expect(ledger()).toBeUndefined()
    const r = await decide({ outcome: 'remove_comment', rule_group: 'harassment', reason: REASON })
    expect(r.status).toBe(200)
    expect(ledger()).toMatchObject({ outcome: 'content_removed', strike: true, content_type: 'comment', severity: 2 })
    expect((ledger() as { strike_expires_at: string | null }).strike_expires_at).toBeTruthy()
    expect((ledger() as { content_snapshot: { body: string } }).content_snapshot.body).toBe('bad words')
    expect(h.ops.some((o) => o.table === 'review_comments' && o.op === 'delete')).toBe(true)
  })

  it('restrict: days required, goes through suspendUser (the existing path) and the target guard', async () => {
    expect((await decide({ outcome: 'restrict', rule_group: 'spam', reason: REASON })).status).toBe(422)
    const r = await decide({ outcome: 'restrict', rule_group: 'spam', restrict_days: 7, reason: REASON })
    expect(r.status).toBe(200)
    expect(h.guard).toHaveBeenCalled()
    expect(h.suspendUser).toHaveBeenCalledWith(expect.anything(), SUBJECT, 'in-168h')
    expect(ledger()).toMatchObject({ outcome: 'restricted', restrict_days: 7, strike: true })
  })

  it('ban: refused below severity 3 unless the strike threshold is reached; at severity 3 it bans and revokes sessions', async () => {
    expect((await decide({ outcome: 'ban', rule_group: 'harassment', reason: REASON })).status).toBe(422)
    expect(h.banUser).not.toHaveBeenCalled(); expect(ledger()).toBeUndefined()
    const r = await decide({ outcome: 'ban', rule_group: 'harassment', severity: 3, reason: REASON })
    expect(r.status).toBe(200)
    expect(h.banUser).toHaveBeenCalled(); expect(h.revoke).toHaveBeenCalledWith(expect.anything(), SUBJECT)
    expect(ledger()).toMatchObject({ outcome: 'banned', severity: 3, strike_expires_at: null })
    // threshold route: 4 active strikes → the 5th may ban at severity 2
    h.ops = []; hh.ledgerInserted = false; h.banUser.mockClear()
    h.strikes = Array.from({ length: 4 }, (_, i) => ({ id: `s${i}`, rule_group: 'spam', feature: 'comment', severity: 1, strike_expires_at: null }))
    expect((await decide({ outcome: 'ban', rule_group: 'harassment', reason: REASON })).status).toBe(200)
  })

  const hideRows = () => h.ops.filter((o) => o.table === 'moderation_actions' && (o.value as { action?: string }).action === 'hide_content').map((o) => o.value as { queue_id: string; notes: string; target_content_id: string })
  const reviewUpdates = () => h.ops.filter((o) => o.table === 'reviews' && o.op === 'update').map((o) => o.value)
  const postTarget = () => { h.target = target({ kind: 'review', feature: 'post' }); h.queueItem = { ...(h.queueItem as object), target_type: 'review' } }
  const opsOf = (table: string, op: string) => h.ops.filter((o) => o.table === table && o.op === op)

  it('restrict and ban on a reported POST record the starting state FIRST, then hide it; the ledger and the rest are unchanged', async () => {
    postTarget()
    expect((await decide({ outcome: 'restrict', rule_group: 'spam', restrict_days: 7, reason: REASON })).status).toBe(200)
    expect(reviewUpdates()).toEqual([{ publication_state: 'RESTRICTED' }])
    expect(hideRows()).toHaveLength(1)
    expect(JSON.parse(hideRows()[0].notes)).toEqual({ tappy_hide_provenance: 1, decision_id: 'dec-new', before: 'PUBLISHED', after: 'RESTRICTED' })
    expect(hideRows()[0]).toMatchObject({ queue_id: QID, target_content_id: TARGET })
    // the record comes BEFORE the hide
    const order = h.ops.filter((o) => (o.table === 'moderation_actions' && (o.value as { action?: string }).action === 'hide_content') || o.table === 'reviews').map((o) => o.table)
    expect(order).toEqual(['moderation_actions', 'reviews'])
    expect(h.suspendUser).toHaveBeenCalledWith(expect.anything(), SUBJECT, 'in-168h')
    expect(ledger()).toMatchObject({ outcome: 'restricted', content_type: 'review', content_id: TARGET, restrict_days: 7, strike: true, content_snapshot: null })

    h.ops = []; hh.ledgerInserted = false; h.reviewState = null; h.actionRows = [] // a legacy row from before the gate: visible
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(200)
    expect(reviewUpdates()).toEqual([{ publication_state: 'RESTRICTED' }])
    expect(JSON.parse(hideRows()[0].notes)).toMatchObject({ before: null, after: 'RESTRICTED' })
    expect(h.banUser).toHaveBeenCalled(); expect(h.revoke).toHaveBeenCalledWith(expect.anything(), SUBJECT)
    expect(ledger()).toMatchObject({ outcome: 'banned', content_type: 'review', content_id: TARGET, severity: 3, strike_expires_at: null })

    // a comment target: the account action happens, no post is touched, nothing is recorded as a hide
    h.ops = []; hh.ledgerInserted = false; h.target = target()
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(200)
    expect(reviewUpdates()).toEqual([]); expect(hideRows()).toHaveLength(0)
  })

  it('a post ALREADY restricted (safety gate, a hold) is not touched and no record is written — on the first attempt AND on a retry; the account action still happens', async () => {
    postTarget(); h.reviewState = 'RESTRICTED'
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(200)
    expect(reviewUpdates()).toEqual([]); expect(hideRows()).toHaveLength(0)
    expect(h.banUser).toHaveBeenCalled()
    // the retry of that same decision (ledger row exists) must not "complete" a record it never had
    h.ops = []; hh.ledgerInserted = false; h.ledgerError = { code: '23505' }; h.banUser.mockClear()
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(200)
    expect(reviewUpdates()).toEqual([]); expect(hideRows()).toHaveLength(0); expect(h.actionRows).toHaveLength(0)
    // not visible before (held by the gate for review): hidden by this decision but recorded as NOT visible before
    h.ops = []; hh.ledgerInserted = false; h.ledgerError = null; h.banUser.mockClear(); h.reviewState = 'UNDER_REVIEW'
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(200)
    expect(JSON.parse(hideRows()[0].notes)).toMatchObject({ before: 'UNDER_REVIEW' })
  })

  it('the record is written, the hide itself fails: 500, account untouched; the retry reuses the record (no second one), finishes the hide and the decision', async () => {
    postTarget()
    h.reviewsError = { message: 'boom' }
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(500)
    expect(opsOf('moderation_decisions', 'insert')).toHaveLength(1)
    expect(hideRows()).toHaveLength(1)
    expect(h.banUser).not.toHaveBeenCalled(); expect(h.revoke).not.toHaveBeenCalled()
    expect(opsOf('moderation_queue', 'update')).toHaveLength(0) // still pending: it stays in the queue, the digest and the desk
    expect(h.emit).not.toHaveBeenCalled(); expect(h.audit).not.toHaveBeenCalled()
    // retry: the database answers 23505 for the same queue item; the hide now works
    h.reviewsError = null; h.ops = []; h.ledgerError = { code: '23505' }
    const r2 = await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })
    expect(r2.status).toBe(200)
    expect((await r2.json()).data.decision_id).toBe('dec-new') // the row attempt 1 wrote: no second strike
    expect(hideRows()).toHaveLength(0)                            // NO second record
    expect(h.actionRows).toHaveLength(1)                          // exactly the one from attempt 1
    expect(reviewUpdates()).toEqual([{ publication_state: 'RESTRICTED' }])
    expect(h.banUser).toHaveBeenCalledTimes(1); expect(h.revoke).toHaveBeenCalledTimes(1)
    expect(queueUpdate()).toMatchObject({ status: 'resolved' }); expect(h.emit).toHaveBeenCalledTimes(1)
  })

  it('the hide LANDED but the request died later (the ban failed): the retry finds the record, sees the post restricted, writes no second record and completes the ban', async () => {
    postTarget()
    h.banUser.mockRejectedValueOnce(new Error('db down'))
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(500)
    expect(h.reviewState).toBe('RESTRICTED'); expect(h.actionRows).toHaveLength(1)
    h.ops = []; h.ledgerError = { code: '23505' }
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(200)
    expect(h.actionRows).toHaveLength(1); expect(reviewUpdates()).toEqual([]) // nothing re-hidden, nothing re-recorded
    expect(h.banUser).toHaveBeenCalledTimes(2)
    expect(JSON.parse((h.actionRows[0] as { notes: string }).notes)).toMatchObject({ decision_id: 'dec-new', before: 'PUBLISHED', after: 'RESTRICTED' })
  })

  it('a record that cannot be written stops the decision BEFORE the post or the account are touched', async () => {
    postTarget(); h.provError = { message: 'boom' }
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(500)
    expect(reviewUpdates()).toEqual([]); expect(h.banUser).not.toHaveBeenCalled(); expect(h.revoke).not.toHaveBeenCalled()
  })

  it('the state changes between the read and the write: it reads again; if it never settles nothing is done to the account (500)', async () => {
    postTarget(); h.reviewMatches = [0, 1]
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(200)
    expect(h.actionRows).toHaveLength(1) // the same starting state: still one record
    h.ops = []; hh.ledgerInserted = false; h.banUser.mockClear(); h.revoke.mockClear(); h.reviewMatches = [0]; h.reviewState = 'PUBLISHED'; h.actionRows = []
    expect((await decide({ outcome: 'ban', rule_group: 'child_safety', reason: REASON })).status).toBe(500)
    expect(h.banUser).not.toHaveBeenCalled(); expect(h.revoke).not.toHaveBeenCalled()
  })

  it('the rule caps the penalty: spam can never be a ban, impersonation never above severity 2', async () => {
    expect((await decide({ outcome: 'ban', rule_group: 'spam', severity: 3, reason: REASON })).status).toBe(422)
    expect((await decide({ outcome: 'warning', rule_group: 'impersonation', severity: 3, reason: REASON })).status).toBe(422)
    expect(h.banUser).not.toHaveBeenCalled(); expect(ledger()).toBeUndefined()
  })

  it('a penalty needs a rule group and a real target; a missing target cannot be sanctioned', async () => {
    expect((await decide({ outcome: 'warning', reason: REASON })).status).toBe(422)
    h.target = target({ exists: false, subjectId: null })
    expect((await decide({ outcome: 'warning', rule_group: 'spam', reason: REASON })).status).toBe(422)
    expect(h.emit).not.toHaveBeenCalled()
  })

  it('a retry after a half-finished attempt reuses the ledger row (23505) — no second strike, the effect still happens', async () => {
    h.ledgerError = { code: '23505' }
    const r = await decide({ outcome: 'restrict', rule_group: 'spam', restrict_days: 3, reason: REASON })
    expect(r.status).toBe(200)
    expect((await r.json()).data.decision_id).toBe('dec-prev')
    expect(h.suspendUser).toHaveBeenCalled()
  })

  it('an item that is already resolved is refused (409); the body is validated (reason too short = 422)', async () => {
    h.queueItem = { ...(h.queueItem as object), status: 'resolved' }
    expect((await decide({ outcome: 'no_violation', reason: REASON })).status).toBe(409)
    h.queueItem = { id: QID, status: 'pending', target_type: 'comment', target_id: TARGET }
    expect((await decide({ outcome: 'no_violation', reason: 'short' })).status).toBe(422)
    expect((await decide({ outcome: 'delete_everything', reason: REASON })).status).toBe(422)
  })

  it('with the desk on, the old resolve route refuses content actions (they must reach the ledger) but still dismisses', async () => {
    const legacy = (kind: string) => LEGACY_RESOLVE(new Request('https://www.tappyai.com/x', { method: 'POST', body: JSON.stringify({ kind, reason: REASON }) }), { params: Promise.resolve({ id: QID }) })
    expect((await legacy('hide')).status).toBe(409)
    expect((await legacy('delete')).status).toBe(409)
    expect(h.ops).toEqual([])
    h.queueItem = { id: QID, status: 'pending', target_type: 'review', target_id: TARGET }
    expect((await legacy('dismiss')).status).toBe(200)
  })

  it('deduplication: a real decision closes the other open reports on the SAME target, with the evidence in their resolution', async () => {
    h.siblings = [{ id: 's1' }, { id: 's2' }]
    const r = await decide({ outcome: 'warning', rule_group: 'spam', reason: REASON })
    expect(r.status).toBe(200)
    const updates = h.ops.filter((o) => o.table === 'moderation_queue' && o.op === 'update').map((o) => o.value as Record<string, unknown>)
    expect(updates).toHaveLength(2)                                   // the item, then its siblings
    expect(updates[1]).toMatchObject({ status: 'resolved', resolved_by: ACTOR })
    expect(String(updates[1].resolution)).toContain(QID)               // evidence: which decision covered them
    expect(String(updates[1].resolution)).toContain(REASON)
    const entry = h.audit.mock.calls[0][0] as { metadata: Record<string, unknown> }
    expect(entry.metadata.siblings_closed).toBe(2)
  })

  it('a dismissal or a hold never closes the other reports', async () => {
    h.siblings = [{ id: 's1' }]
    await decide({ outcome: 'no_violation', reason: REASON })
    expect(h.ops.filter((o) => o.table === 'moderation_queue' && o.op === 'update')).toHaveLength(1)
    h.ops = []; hh.ledgerInserted = false
    h.target = target({ kind: 'review', feature: 'post' }); h.queueItem = { ...(h.queueItem as object), target_type: 'review' }   // a hold hides a POST only
    expect((await decide({ outcome: 'hold', reason: REASON })).status).toBe(200)
    expect(h.ops.filter((o) => o.table === 'moderation_queue' && o.op === 'update')).toHaveLength(1)
  })

  it('a failure closing the siblings never undoes the decision', async () => {
    const err = vi.spyOn(console, 'error').mockImplementation(() => {})
    h.siblingError = { message: 'db down' }
    const r = await decide({ outcome: 'warning', rule_group: 'spam', reason: REASON })
    expect(r.status).toBe(200)
    expect(((h.audit.mock.calls[0][0]) as { metadata: Record<string, unknown> }).metadata.siblings_closed).toBe(0)
    err.mockRestore()
  })

  it('the audit entry names the decision and the rule — never the reported text or the reporter', async () => {
    await decide({ outcome: 'warning', rule_group: 'spam', reason: REASON })
    const entry = h.audit.mock.calls[0][0] as { action: string; metadata: Record<string, unknown> }
    expect(entry.action).toBe('moderation.warn')
    expect(JSON.stringify(entry)).not.toContain('bad words')
    expect(Object.keys(entry.metadata)).not.toContain('reported_by')
  })
})
