import { describe, it, expect, vi, beforeEach } from 'vitest'
import { createHash } from 'node:crypto'

// POST /api/iap/google — the Android app reports a Google Play purchase (Android request 29/11/2026). Nothing the client says is trusted: Google's own answer decides the product, the account (the
// SHA-256 of the user id the app gave Google), the state and the period. A token belongs to ONE account; the 7-day pack is one per account for life; a longer plan from another source is kept; a Google outage
// writes nothing. Closed (503) when the Play service account is not configured, in every environment.
const U1 = '11111111-1111-4111-8111-111111111111'
const U2 = '22222222-2222-4222-8222-222222222222'
const sha = (s: string) => createHash('sha256').update(s).digest('hex')
const ref = (t: string) => `google_${sha(t)}`

const h = vi.hoisted(() => {
  const s = {
    user: { id: '11111111-1111-4111-8111-111111111111', is_anonymous: false } as { id: string; is_anonymous?: boolean } | null,
    client: null as null | Record<string, unknown>,
    subs: [] as Array<Record<string, unknown>>, ledger: [] as Array<Record<string, unknown>>, orders: [] as Array<Record<string, unknown>>,
    upserts: [] as Array<Record<string, unknown>>, applies: [] as Array<Record<string, unknown>>,
    readError: null as null | { message: string }, upsertError: null as null | { message: string },
    applyThrows: null as null | Error | { code: string },
    acks: [] as string[],
  }
  return s
})
vi.mock('@/lib/auth/getRequestUser', () => ({ getRequestUser: async () => ({ user: h.user, supabase: {} }) }))
vi.mock('@/lib/google-play/api', async () => {
  const actual = await vi.importActual<typeof import('@/lib/google-play/api')>('@/lib/google-play/api')
  return { ...actual, playClientFromEnv: () => h.client }
})
vi.mock('@/lib/payments/grantPlan', async () => {
  const actual = await vi.importActual<typeof import('@/lib/payments/grantPlan')>('@/lib/payments/grantPlan')
  return {
    ...actual,
    applyEntitlement: async (input: Record<string, unknown>) => {
      h.applies.push(input)
      if (h.applyThrows) { const e = h.applyThrows as { code?: string }; throw e instanceof Error ? e : new actual.EntitlementWriteError(e.code) }
      return { status: 'applied', changed: true, plan: input.plan, beforeEnd: null, afterEnd: null }
    },
  }
})
vi.mock('@/lib/supabase/admin', () => ({
  createAdminClient: () => ({
    from: (table: string) => {
      const filters: Array<[string, 'eq' | 'neq', unknown]> = []
      const store = () => (table === 'subscriptions' ? h.subs : table === 'entitlement_ledger' ? h.ledger : h.orders)
      const rows = () => store().filter((r) => filters.every(([c, op, v]) => (op === 'eq' ? r[c] === v : r[c] !== v)))
      const q: Record<string, unknown> = {}
      q.select = () => q
      q.eq = (c: string, v: unknown) => { filters.push([c, 'eq', v]); return q }
      q.neq = (c: string, v: unknown) => { filters.push([c, 'neq', v]); return q }
      q.limit = () => q
      q.maybeSingle = async () => ({ data: h.readError ? null : (rows()[0] ?? null), error: h.readError })
      q.upsert = async (row: Record<string, unknown>) => { h.upserts.push(row); return { error: h.upsertError } }
      ;(q as { then: unknown }).then = (res: (v: unknown) => unknown) => res({ data: h.readError ? null : rows(), error: h.readError })
      return q
    },
  }),
}))
import { POST } from './route'
import { GooglePlayError } from '@/lib/google-play/api'

const FUTURE = '2099-01-01T00:00:00Z'
const subAnswer = (over: Record<string, unknown> = {}) => ({
  subscriptionState: 'SUBSCRIPTION_STATE_ACTIVE', lineItems: [{ productId: 'tappy_promax_1m', expiryTime: FUTURE, autoRenewingPlan: { autoRenewEnabled: true } }],
  externalAccountIdentifiers: { obfuscatedExternalAccountId: sha(U1) }, latestOrderId: 'GPA.1', acknowledgementState: 'ACKNOWLEDGEMENT_STATE_PENDING', ...over,
})
const NOW = Date.now()
const packAnswer = (over: Record<string, unknown> = {}) => ({ purchaseState: 0, purchaseTimeMillis: String(NOW - 3_600_000), obfuscatedExternalAccountId: sha(U1), acknowledgementState: 0, orderId: 'GPA.9', ...over })
function client(o: { sub?: unknown; pack?: unknown; subError?: Error; packError?: Error; ackError?: Error } = {}) {
  return {
    getSubscription: vi.fn(async () => { if (o.subError) throw o.subError; return o.sub ?? subAnswer() }),
    getProduct: vi.fn(async () => { if (o.packError) throw o.packError; return o.pack ?? packAnswer() }),
    acknowledgeSubscription: vi.fn(async (_p: string, t: string) => { if (o.ackError) throw o.ackError; h.acks.push(`sub:${t}`) }),
    acknowledgeProduct: vi.fn(async (_p: string, t: string) => { if (o.ackError) throw o.ackError; h.acks.push(`product:${t}`) }),
  }
}
const post = (body: unknown) => POST(new Request('https://www.tappyai.com/api/iap/google', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) }))
const SUB = { productId: 'tappy_promax_1m', purchaseToken: 'tok-sub-1', orderId: 'GPA.1' }
const PACK = { productId: 'tappy_pip_1w', purchaseToken: 'tok-pack-1', orderId: 'GPA.9' }

beforeEach(() => {
  h.user = { id: U1, is_anonymous: false }; h.client = client(); h.subs = []; h.ledger = []; h.orders = []; h.upserts = []; h.applies = []
  h.readError = null; h.upsertError = null; h.applyThrows = null; h.acks = []
  vi.spyOn(console, 'error').mockImplementation(() => {}); vi.spyOn(console, 'info').mockImplementation(() => {}); vi.spyOn(console, 'warn').mockImplementation(() => {})
})

describe('who may call, and what it must send', () => {
  it('401 without a session and for a guest; nothing is asked of Google', async () => {
    h.user = null
    expect((await post(SUB)).status).toBe(401)
    h.user = { id: U1, is_anonymous: true }
    expect((await post(SUB)).status).toBe(401)
    expect((h.client as ReturnType<typeof client>).getSubscription).not.toHaveBeenCalled()
  })
  it('400 for a product we do not sell (Milo, Sunny, anything else) and for a missing or oversized token', async () => {
    for (const body of [{ ...SUB, productId: 'tappy_milo_6m' }, { ...SUB, productId: 'tappy_sunny_12m' }, { ...SUB, productId: 'x' }, { productId: 'tappy_promax_1m' }, { ...SUB, purchaseToken: '' }, { ...SUB, purchaseToken: 'x'.repeat(5000) }, { ...SUB, purchaseToken: 42 }]) {
      expect((await post(body)).status).toBe(400)
    }
    expect((h.client as ReturnType<typeof client>).getSubscription).not.toHaveBeenCalled()
    expect(h.upserts).toEqual([])
  })
  it('400 for a body that is not JSON', async () => {
    const res = await POST(new Request('https://www.tappyai.com/api/iap/google', { method: 'POST', body: 'nope' }))
    expect(res.status).toBe(400)
  })
})

describe('🚨 closed when Google is not configured', () => {
  it('503 not_configured: the client\'s word is never trusted instead, and nothing is written', async () => {
    h.client = null
    const res = await post(SUB)
    expect(res.status).toBe(503)
    expect((await res.json()).error).toBe('not_configured')
    expect(h.upserts).toEqual([]); expect(h.applies).toEqual([])
  })
})

describe('a subscription', () => {
  it('grants the plan Google confirms: ledger (channel android, extend_to the expiry), the row (source google_play, bound by the hashed token), acknowledged on Google', async () => {
    const res = await post(SUB)
    expect(res.status).toBe(200)
    expect(await res.json()).toEqual({ plan: 'promax1m', isPro: true, acknowledged: true, currentPeriodEnd: new Date(FUTURE).toISOString() })
    expect(h.applies[0]).toMatchObject({ userId: U1, plan: 'promax1m', channel: 'android', externalRef: ref('tok-sub-1'), mode: 'extend_to', expiresAt: new Date(FUTURE) })
    expect(h.upserts[0]).toMatchObject({ user_id: U1, stripe_sub_id: ref('tok-sub-1'), plan: 'promax1m', source: 'google_play', status: 'active', cancel_at_period_end: false, current_period_end: new Date(FUTURE).toISOString() })
    expect(h.acks).toEqual(['sub:tok-sub-1'])
    expect(JSON.stringify(h.upserts)).not.toContain('tok-sub-1')
  })
  it('the plan comes from GOOGLE\'s product, mapped by the plan table (momo, coco, promax3m)', async () => {
    for (const [productId, plan] of [['tappy_momo_1m', 'momo'], ['tappy_coco_3m', 'coco'], ['tappy_promax_3m', 'promax3m']] as const) {
      h.upserts = []
      h.client = client({ sub: subAnswer({ lineItems: [{ productId, expiryTime: FUTURE }] }) })
      const body = await (await post({ productId, purchaseToken: `t-${productId}` })).json()
      expect(body.plan).toBe(plan)
      expect(h.upserts[0]).toMatchObject({ plan })
    }
  })
  it('an acknowledge Google refuses is reported as acknowledged: false (the app acknowledges), the grant stands; an already acknowledged purchase is not acknowledged again', async () => {
    h.client = client({ ackError: new GooglePlayError('unavailable', 500) })
    expect((await (await post(SUB)).json())).toMatchObject({ isPro: true, acknowledged: false })
    h.client = client({ sub: subAnswer({ acknowledgementState: 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED' }) })
    const c = h.client as ReturnType<typeof client>
    expect((await (await post({ ...SUB, purchaseToken: 'tok-2' })).json())).toMatchObject({ isPro: true, acknowledged: true })
    expect(c.acknowledgeSubscription).not.toHaveBeenCalled()
  })
  it('a canceled subscription that has not run out grants until its end and will not renew', async () => {
    h.client = client({ sub: subAnswer({ subscriptionState: 'SUBSCRIPTION_STATE_CANCELED', lineItems: [{ productId: 'tappy_promax_1m', expiryTime: FUTURE, autoRenewingPlan: { autoRenewEnabled: false } }] }) })
    await post(SUB)
    expect(h.upserts[0]).toMatchObject({ cancel_at_period_end: true })
  })
  it('an upgrade or resubscribe chain stays bound to the FIRST purchase token', async () => {
    h.client = client({ sub: subAnswer({ linkedPurchaseToken: 'first-token' }) })
    await post({ ...SUB, purchaseToken: 'new-token' })
    expect(h.upserts[0]).toMatchObject({ stripe_sub_id: ref('first-token') })
    expect(h.applies[0]).toMatchObject({ externalRef: ref('first-token') })
  })
  it('🚨 a purchase made for ANOTHER account is refused (400) and nothing is written', async () => {
    h.client = client({ sub: subAnswer({ externalAccountIdentifiers: { obfuscatedExternalAccountId: sha(U2) } }) })
    const res = await post(SUB)
    expect(res.status).toBe(400)
    expect(h.upserts).toEqual([]); expect(h.applies).toEqual([]); expect(h.acks).toEqual([])
  })
  it('🚨 a purchase with no account id at all is refused too', async () => {
    h.client = client({ sub: subAnswer({ externalAccountIdentifiers: undefined }) })
    expect((await post(SUB)).status).toBe(400)
    expect(h.upserts).toEqual([])
  })
  it('🚨 the product Google reports must be the one the client claimed (400 invalid_product)', async () => {
    h.client = client({ sub: subAnswer({ lineItems: [{ productId: 'tappy_coco_3m', expiryTime: FUTURE }] }) })
    const res = await post(SUB)
    expect(res.status).toBe(400)
    expect((await res.json()).error).toBe('invalid_product')
    expect(h.upserts).toEqual([])
  })
  it('🚨 a token already bound to another account is 409 (one purchase, one account), by the hashed token in the row or in the ledger', async () => {
    h.subs = [{ user_id: U2, stripe_sub_id: ref('tok-sub-1') }]
    const res = await post(SUB)
    expect(res.status).toBe(409)
    expect((await res.json()).error).toBe('transaction_in_use')
    expect(h.upserts).toEqual([]); expect(h.acks).toEqual([])
    h.subs = []; h.ledger = [{ user_id: U2, external_ref: ref('tok-sub-1') }]
    expect((await post(SUB)).status).toBe(409)
  })
  it('the SAME account sending its token again (restore, a second device) is the normal update', async () => {
    h.subs = [{ user_id: U1, stripe_sub_id: ref('tok-sub-1') }]
    expect((await post(SUB)).status).toBe(200)
  })
  it('a lapsed or pending subscription is answered 200 isPro false with NO plan (the app must not read it as confirmed) and writes nothing', async () => {
    h.client = client({ sub: subAnswer({ subscriptionState: 'SUBSCRIPTION_STATE_EXPIRED' }) })
    const body = await (await post(SUB)).json()
    expect(body).toMatchObject({ isPro: false, acknowledged: false })
    expect(body).not.toHaveProperty('plan')
    expect(h.upserts).toEqual([]); expect(h.acks).toEqual([])
  })
  it('a plan the account holds from another source that lasts longer is kept: nothing written, the app told so', async () => {
    h.subs = [{ user_id: U1, stripe_sub_id: 'sepay_1', plan: 'coco', status: 'active', current_period_end: '2100-01-01T00:00:00Z', source: 'web_sepay' }]
    const body = await (await post(SUB)).json()
    expect(body).toMatchObject({ isPro: true, plan: 'coco', kept: 'existing_plan', acknowledged: false })
    expect(h.upserts).toEqual([]); expect(h.applies).toEqual([])
  })
  it('🚨 a Google outage or a refused credential is 503 verify_unavailable and the stored row is NOT touched', async () => {
    h.subs = [{ user_id: U1, stripe_sub_id: ref('old'), plan: 'momo', status: 'active', current_period_end: FUTURE, source: 'google_play' }]
    h.client = client({ subError: new GooglePlayError('unavailable', 503) })
    const res = await post(SUB)
    expect(res.status).toBe(503)
    expect((await res.json()).error).toBe('verify_unavailable')
    expect(h.upserts).toEqual([]); expect(h.applies).toEqual([])
  })
  it('a token Google says is not a purchase is 400 invalid_transaction', async () => {
    h.client = client({ subError: new GooglePlayError('invalid', 400) })
    const res = await post(SUB)
    expect(res.status).toBe(400)
    expect((await res.json()).error).toBe('invalid_transaction')
  })
  it('a database that cannot be read is 503, never a guess; a failed row write is 500 sync_failed', async () => {
    h.readError = { message: 'down' }
    expect((await post(SUB)).status).toBe(503)
    h.readError = null; h.upsertError = { message: 'boom' }
    expect((await post(SUB)).status).toBe(500)
  })
  it('a ledger failure does not stop the row (as on iOS): the person has what they paid for', async () => {
    h.applyThrows = new Error('rpc down')
    expect((await post(SUB)).status).toBe(200)
    expect(h.upserts).toHaveLength(1)
  })
})

describe('the 7-day pack (one-time)', () => {
  it('grants pip for the purchase time plus 7 days, stacked, with the pack acknowledged on Google', async () => {
    const res = await post(PACK)
    expect(res.status).toBe(200)
    const bought = NOW - 3_600_000
    const end = new Date(bought + 7 * 86_400_000)
    expect(await res.json()).toEqual({ plan: 'pip', isPro: true, acknowledged: true, currentPeriodEnd: end.toISOString() })
    expect(h.applies[0]).toMatchObject({ userId: U1, plan: 'pip', channel: 'android', externalRef: ref('tok-pack-1'), mode: 'stack', baseAt: new Date(bought), expiresAt: end })
    expect(h.upserts[0]).toMatchObject({ plan: 'pip', source: 'google_play', status: 'active', current_period_end: end.toISOString() })
    expect(h.acks).toEqual(['product:tok-pack-1'])
  })
  it('a replay of an old pack adds no time: its 7 days are over, so 200 isPro false, no plan, nothing written', async () => {
    h.client = client({ pack: packAnswer({ purchaseTimeMillis: String(NOW - 9 * 86_400_000) }) })
    const body = await (await post(PACK)).json()
    expect(body).toMatchObject({ isPro: false }); expect(body).not.toHaveProperty('plan')
    expect(h.upserts).toEqual([]); expect(h.applies).toEqual([])
  })
  it('a pack still pending on Google is not granted and is not acknowledged', async () => {
    h.client = client({ pack: packAnswer({ purchaseState: 2 }) })
    const body = await (await post(PACK)).json()
    expect(body).toMatchObject({ isPro: false }); expect(body).not.toHaveProperty('plan')
    expect(h.acks).toEqual([]); expect(h.upserts).toEqual([])
  })
  it('🚨 another account\'s pack is refused, and a pack token already bound elsewhere is 409', async () => {
    h.client = client({ pack: packAnswer({ obfuscatedExternalAccountId: sha(U2) }) })
    expect((await post(PACK)).status).toBe(400)
    h.client = client()
    h.ledger = [{ user_id: U2, external_ref: ref('tok-pack-1') }]
    expect((await post(PACK)).status).toBe(409)
    expect(h.upserts).toEqual([])
  })
  it('🚨 pip is one per account for life: any other Pip grant or a paid web Pip order refuses (409 pip_already_used)', async () => {
    h.ledger = [{ user_id: U1, plan: 'pip', external_ref: 'apple_999' }]
    const res = await post(PACK)
    expect(res.status).toBe(409)
    expect((await res.json()).error).toBe('pip_already_used')
    h.ledger = []; h.orders = [{ user_id: U1, plan: 'pip', status: 'paid' }]
    expect((await post(PACK)).status).toBe(409)
    expect(h.upserts).toEqual([])
  })
  it('the same pack token again is not "another" pip (restore): it is the normal path', async () => {
    h.ledger = [{ user_id: U1, plan: 'pip', external_ref: ref('tok-pack-1') }]
    expect((await post(PACK)).status).toBe(200)
  })
  it('the database\'s one-Pip unique index closing a race is 409; any other ledger failure is 503 with nothing in the row', async () => {
    h.applyThrows = { code: '23505' }
    expect((await post(PACK)).status).toBe(409)
    h.applyThrows = new Error('rpc down')
    expect((await post(PACK)).status).toBe(503)
    expect(h.upserts).toEqual([])
  })
  it('a longer plan from another source is kept for the pack too', async () => {
    h.subs = [{ user_id: U1, stripe_sub_id: 'apple_1', plan: 'promax3m', status: 'active', current_period_end: '2100-01-01T00:00:00Z', source: 'apple_iap' }]
    expect(await (await post(PACK)).json()).toMatchObject({ isPro: true, plan: 'promax3m', kept: 'existing_plan' })
    expect(h.upserts).toEqual([])
  })
  it('a Google outage on the pack is 503 and nothing is written', async () => {
    h.client = client({ packError: new GooglePlayError('unavailable', 500) })
    expect((await post(PACK)).status).toBe(503)
    expect(h.upserts).toEqual([])
  })
})
