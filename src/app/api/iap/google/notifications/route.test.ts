import { describe, it, expect, vi, beforeEach } from 'vitest'
import { createHash } from 'node:crypto'

// POST /api/iap/google/notifications — Google Play Real-time developer notifications (Pub/Sub push). The push is authenticated (Google-signed OIDC token); the payload is only a POINTER: the state is
// always re-read from Google before anything is written. The account row is found by the hashed purchase token. Duplicates and unknown tokens answer 200 (Pub/Sub must not retry them); a Google outage
// or a failed write answers 500 (Pub/Sub retries).
const U1 = '11111111-1111-4111-8111-111111111111'
const sha = (s: string) => createHash('sha256').update(s).digest('hex')
const ref = (t: string) => `google_${sha(t)}`

const h = vi.hoisted(() => ({
  auth: 'ok' as 'ok' | 'not_configured' | 'unauthorized',
  client: null as null | Record<string, unknown>,
  subs: [] as Array<Record<string, unknown>>,
  updates: [] as Array<{ patch: Record<string, unknown>; ref: unknown }>,
  applies: [] as Array<Record<string, unknown>>,
  applyThrows: false, updateError: null as null | { message: string }, readError: null as null | { message: string },
}))
vi.mock('@/lib/google-play/rtdnAuth', () => ({ verifyPubSubPush: async () => h.auth }))
vi.mock('@/lib/google-play/api', async () => {
  const actual = await vi.importActual<typeof import('@/lib/google-play/api')>('@/lib/google-play/api')
  return { ...actual, playClientFromEnv: () => h.client }
})
vi.mock('@/lib/payments/grantPlan', async () => {
  const actual = await vi.importActual<typeof import('@/lib/payments/grantPlan')>('@/lib/payments/grantPlan')
  return { ...actual, applyEntitlement: async (i: Record<string, unknown>) => { h.applies.push(i); if (h.applyThrows) throw new actual.EntitlementWriteError('XX000'); return { status: 'applied', changed: true, plan: i.plan, beforeEnd: null, afterEnd: null } } }
})
vi.mock('@/lib/supabase/admin', () => ({
  createAdminClient: () => ({
    from: () => {
      const filters: Array<[string, unknown]> = []
      const q: Record<string, unknown> = {}
      q.select = () => q
      q.eq = (c: string, v: unknown) => { filters.push([c, v]); return q }
      q.maybeSingle = async () => ({ data: h.readError ? null : (h.subs.find((r) => filters.every(([c, v]) => r[c] === v)) ?? null), error: h.readError })
      q.update = (patch: Record<string, unknown>) => ({ eq: async (_c: string, v: unknown) => { h.updates.push({ patch, ref: v }); return { error: h.updateError } } })
      return q
    },
  }),
}))
import { POST } from './route'
import { GooglePlayError } from '@/lib/google-play/api'

const FUTURE = '2099-01-01T00:00:00Z'
const answer = (over: Record<string, unknown> = {}) => ({
  subscriptionState: 'SUBSCRIPTION_STATE_ACTIVE', lineItems: [{ productId: 'tappy_promax_1m', expiryTime: FUTURE, autoRenewingPlan: { autoRenewEnabled: true } }],
  externalAccountIdentifiers: { obfuscatedExternalAccountId: sha(U1) }, latestOrderId: 'GPA.2', ...over,
})
const getSubscription = vi.fn(async (_t: string): Promise<unknown> => answer())
function push(message: unknown, extra: Record<string, unknown> = {}) {
  const data = Buffer.from(JSON.stringify(message)).toString('base64')
  return POST(new Request('https://www.tappyai.com/api/iap/google/notifications', { method: 'POST', headers: { 'content-type': 'application/json', authorization: 'Bearer t' }, body: JSON.stringify({ message: { data, messageId: 'm1', ...extra }, subscription: 'projects/p/subscriptions/s' }) }))
}
const subNote = (notificationType: number, purchaseToken = 'tok-1') => ({ version: '1.0', packageName: 'com.tappyai.app', eventTimeMillis: '1', subscriptionNotification: { version: '1.0', notificationType, purchaseToken, subscriptionId: 'tappy_promax_1m' } })
const row = (over: Record<string, unknown> = {}) => ({ user_id: U1, stripe_sub_id: ref('tok-1'), plan: 'promax1m', status: 'active', ...over })

beforeEach(() => {
  h.auth = 'ok'; h.subs = [row()]; h.updates = []; h.applies = []; h.applyThrows = false; h.updateError = null; h.readError = null
  getSubscription.mockReset(); getSubscription.mockImplementation(async () => answer())
  h.client = { getSubscription, getProduct: vi.fn(), acknowledgeSubscription: vi.fn(), acknowledgeProduct: vi.fn() }
  vi.spyOn(console, 'error').mockImplementation(() => {}); vi.spyOn(console, 'info').mockImplementation(() => {}); vi.spyOn(console, 'warn').mockImplementation(() => {})
})

describe('the push is authenticated, or nothing happens', () => {
  it('401 when the Google-signed token is missing or wrong; 503 when RTDN is not configured; nothing is read or written', async () => {
    h.auth = 'unauthorized'
    expect((await push(subNote(2))).status).toBe(401)
    h.auth = 'not_configured'
    expect((await push(subNote(2))).status).toBe(503)
    expect(getSubscription).not.toHaveBeenCalled(); expect(h.updates).toEqual([]); expect(h.applies).toEqual([])
  })
})

describe('the message', () => {
  it('a test notification, another app\'s package, a message we do not act on, and a body that is not a message are all 200 and do nothing', async () => {
    expect((await push({ version: '1.0', packageName: 'com.tappyai.app', eventTimeMillis: '1', testNotification: { version: '1.0' } })).status).toBe(200)
    expect((await push({ ...subNote(2), packageName: 'com.other.app' })).status).toBe(200)
    expect((await push({ version: '1.0', packageName: 'com.tappyai.app', eventTimeMillis: '1', oneTimeProductNotification: { notificationType: 1, purchaseToken: 'x', sku: 'tappy_pip_1w' } })).status).toBe(200)
    const bad = await POST(new Request('https://www.tappyai.com/api/iap/google/notifications', { method: 'POST', headers: { authorization: 'Bearer t' }, body: '{"message":{"data":"!!!not base64 json!!!"}}' }))
    expect(bad.status).toBe(200)
    expect(getSubscription).not.toHaveBeenCalled(); expect(h.updates).toEqual([])
  })
})

describe('a subscription notification re-reads Google, then writes what Google says', () => {
  it('a renewal extends to the expiry Google states (ledger entry per renewal order) and keeps the row active', async () => {
    const res = await push(subNote(2))
    expect(res.status).toBe(200)
    expect(getSubscription).toHaveBeenCalledWith('tok-1')
    expect(h.applies[0]).toMatchObject({ userId: U1, plan: 'promax1m', channel: 'android', mode: 'extend_to', expiresAt: new Date(FUTURE), externalRef: `${ref('tok-1')}:GPA.2` })
    expect(h.updates[0]).toEqual({ ref: ref('tok-1'), patch: expect.objectContaining({ status: 'active', plan: 'promax1m', current_period_end: new Date(FUTURE).toISOString(), cancel_at_period_end: false }) })
  })
  it('the payload is only a pointer: the type in the message does not decide, the state Google returns does (a "renewed" message for an expired subscription writes canceled)', async () => {
    getSubscription.mockImplementation(async () => answer({ subscriptionState: 'SUBSCRIPTION_STATE_EXPIRED', lineItems: [{ productId: 'tappy_promax_1m', expiryTime: '2020-01-01T00:00:00Z' }] }))
    await push(subNote(2))
    expect(h.applies).toEqual([])
    expect(h.updates[0]!.patch).toMatchObject({ status: 'canceled' })
  })
  it('on hold is past_due with no access granted; a cancel keeps access until the end and stops renewal', async () => {
    getSubscription.mockImplementation(async () => answer({ subscriptionState: 'SUBSCRIPTION_STATE_ON_HOLD' }))
    await push(subNote(5))
    expect(h.updates[0]!.patch).toMatchObject({ status: 'past_due' }); expect(h.applies).toEqual([])
    h.updates = []
    getSubscription.mockImplementation(async () => answer({ subscriptionState: 'SUBSCRIPTION_STATE_CANCELED', lineItems: [{ productId: 'tappy_promax_1m', expiryTime: FUTURE, autoRenewingPlan: { autoRenewEnabled: false } }] }))
    await push(subNote(3))
    expect(h.updates[0]!.patch).toMatchObject({ status: 'active', cancel_at_period_end: true })
  })
  it('an upgrade chain: the new token is found through the linked (first) token', async () => {
    getSubscription.mockImplementation(async () => answer({ linkedPurchaseToken: 'tok-1' }))
    expect((await push(subNote(4, 'tok-new'))).status).toBe(200)
    expect(h.updates[0]!.ref).toBe(ref('tok-1'))
  })
  it('an unknown token is 200 (the verify route creates the row at the first purchase); no write', async () => {
    h.subs = []
    expect((await push(subNote(2, 'tok-unknown'))).status).toBe(200)
    expect(h.updates).toEqual([]); expect(h.applies).toEqual([])
  })
  it('🚨 a row whose account is not the one Google reports is left alone', async () => {
    getSubscription.mockImplementation(async () => answer({ externalAccountIdentifiers: { obfuscatedExternalAccountId: sha('33333333-3333-4333-8333-333333333333') } }))
    expect((await push(subNote(2))).status).toBe(200)
    expect(h.updates).toEqual([]); expect(h.applies).toEqual([])
  })
  it('a token Google says is not a purchase is 200 (retrying cannot help); a Google outage is 500 (Pub/Sub retries) and nothing is written', async () => {
    getSubscription.mockImplementation(async () => { throw new GooglePlayError('invalid', 410) })
    expect((await push(subNote(2))).status).toBe(200)
    getSubscription.mockImplementation(async () => { throw new GooglePlayError('unavailable', 503) })
    expect((await push(subNote(2))).status).toBe(500)
    expect(h.updates).toEqual([])
  })
  it('a failed row write is 500 so Pub/Sub retries; a ledger failure alone does not stop the row', async () => {
    h.updateError = { message: 'down' }
    expect((await push(subNote(2))).status).toBe(500)
    h.updateError = null; h.updates = []; h.applyThrows = true
    expect((await push(subNote(2))).status).toBe(200)
    expect(h.updates).toHaveLength(1)
  })
  it('the same notification twice is harmless: the ledger entry is per renewal order, the row update is idempotent', async () => {
    await push(subNote(2)); await push(subNote(2))
    expect(new Set(h.applies.map((a) => a.externalRef)).size).toBe(1)
  })
})

describe('a voided purchase (refund, chargeback) removes the access', () => {
  const voided = (token = 'tok-1', productType = 1) => ({ version: '1.0', packageName: 'com.tappyai.app', eventTimeMillis: '1', voidedPurchaseNotification: { purchaseToken: token, orderId: 'GPA.2', productType, refundType: 1 } })
  it('revokes the store entitlement and marks the row canceled, found by the hashed token', async () => {
    expect((await push(voided())).status).toBe(200)
    expect(h.applies[0]).toMatchObject({ userId: U1, plan: null, channel: 'android', mode: 'revoke_store', externalRef: `${ref('tok-1')}:void:GPA.2` })
    expect(h.updates[0]).toEqual({ ref: ref('tok-1'), patch: expect.objectContaining({ status: 'canceled' }) })
  })
  it('works for the 7-day pack too (product type 2); an unknown token is 200 with nothing written', async () => {
    h.subs = [row({ stripe_sub_id: ref('tok-pack'), plan: 'pip' })]
    expect((await push(voided('tok-pack', 2))).status).toBe(200)
    expect(h.updates[0]!.ref).toBe(ref('tok-pack'))
    h.updates = []; h.applies = []
    expect((await push(voided('nobody', 2))).status).toBe(200)
    expect(h.updates).toEqual([]); expect(h.applies).toEqual([])
  })
  it('a failed write is 500 (retry)', async () => {
    h.updateError = { message: 'down' }
    expect((await push(voided())).status).toBe(500)
  })
})
