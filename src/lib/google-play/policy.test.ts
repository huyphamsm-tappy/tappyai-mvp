import { describe, it, expect } from 'vitest'
import { createHash } from 'node:crypto'
import { PLAN_CONFIG } from '@/lib/plans/planConfig'
import {
  GOOGLE_PLAY_PRODUCT_IDS, googlePlanForProduct, isOneTimeProduct, accountIdFor, tokenRef, checkSubscription, checkOneTime, keepsLongerOtherPlan, subscriptionStatusFor,
} from './policy'

// A Google Play answer proves Google knows the purchase. It does NOT prove the purchase is OURS, for THIS account, for THIS product. Everything below is decided from Google's own answer
// (never from the client's claim): the product is one we sell, the obfuscated account id is the hash of the caller, the state still entitles, the period is ours to compute for the pack.
const U1 = '11111111-1111-4111-8111-111111111111'
const U2 = '22222222-2222-4222-8222-222222222222'
const NOW = new Date('2026-11-30T05:00:00Z')
const sha = (s: string) => createHash('sha256').update(s).digest('hex')
const sub = (over: Record<string, unknown> = {}) => ({
  subscriptionState: 'SUBSCRIPTION_STATE_ACTIVE',
  lineItems: [{ productId: 'tappy_promax_1m', expiryTime: '2026-12-30T05:00:00Z', autoRenewingPlan: { autoRenewEnabled: true } }],
  externalAccountIdentifiers: { obfuscatedExternalAccountId: sha(U1) },
  latestOrderId: 'GPA.1', acknowledgementState: 'ACKNOWLEDGEMENT_STATE_PENDING', ...over,
})

describe('the products we sell', () => {
  it('maps exactly the five Play products to their plans, from the plan table; Milo and Sunny are not sold', () => {
    expect(GOOGLE_PLAY_PRODUCT_IDS).toEqual(['tappy_pip_1w', 'tappy_momo_1m', 'tappy_promax_1m', 'tappy_coco_3m', 'tappy_promax_3m'])
    expect(googlePlanForProduct('tappy_pip_1w')).toBe('pip')
    expect(googlePlanForProduct('tappy_momo_1m')).toBe('momo')
    expect(googlePlanForProduct('tappy_promax_1m')).toBe('promax1m')
    expect(googlePlanForProduct('tappy_coco_3m')).toBe('coco')
    expect(googlePlanForProduct('tappy_promax_3m')).toBe('promax3m')
    for (const id of [PLAN_CONFIG.milo.storeProductId, PLAN_CONFIG.sunny.storeProductId, 'tappy_other', '', null, undefined, 'tappy_pip_1w:x']) expect(googlePlanForProduct(id as never)).toBeNull()
  })
  it('only the 7-day pack is a one-time product', () => {
    expect(isOneTimeProduct('tappy_pip_1w')).toBe(true)
    expect(isOneTimeProduct('tappy_momo_1m')).toBe(false)
  })
})

describe('binding a purchase to an account', () => {
  it('the account id Google holds is the SHA-256 (lowercase hex) of the lowercase user id', () => {
    expect(accountIdFor(U1)).toBe(sha(U1))
    expect(accountIdFor(U1.toUpperCase())).toBe(sha(U1))
    expect(accountIdFor(U1)).toMatch(/^[0-9a-f]{64}$/)
    expect(accountIdFor(U1)).not.toBe(accountIdFor(U2))
  })
  it('a token is bound as google_<sha256 of the token>, never the raw token', () => {
    expect(tokenRef('tok-123')).toBe(`google_${sha('tok-123')}`)
    expect(tokenRef('tok-123')).not.toContain('tok-123')
  })
})

describe('checkSubscription', () => {
  const ctx = { userId: U1, productId: 'tappy_promax_1m', now: NOW }
  it('accepts an active subscription of this account and product, with the expiry Google states', () => {
    const r = checkSubscription(sub(), ctx)
    expect(r).toMatchObject({ ok: true, expiresAt: new Date('2026-12-30T05:00:00Z'), autoRenew: true, acknowledged: false, orderId: 'GPA.1' })
  })
  it('accepts a grace period (the person still has access) and a canceled one that has not run out (access until the end, no renewal)', () => {
    expect(checkSubscription(sub({ subscriptionState: 'SUBSCRIPTION_STATE_IN_GRACE_PERIOD' }), ctx)).toMatchObject({ ok: true })
    const c = checkSubscription(sub({ subscriptionState: 'SUBSCRIPTION_STATE_CANCELED', lineItems: [{ productId: 'tappy_promax_1m', expiryTime: '2026-12-30T05:00:00Z', autoRenewingPlan: { autoRenewEnabled: false } }] }), ctx)
    expect(c).toMatchObject({ ok: true, autoRenew: false })
  })
  it.each(['SUBSCRIPTION_STATE_PENDING', 'SUBSCRIPTION_STATE_ON_HOLD', 'SUBSCRIPTION_STATE_PAUSED', 'SUBSCRIPTION_STATE_EXPIRED', 'SUBSCRIPTION_STATE_PENDING_PURCHASE_CANCELED', undefined])('refuses %s as not active', (state) => {
    expect(checkSubscription(sub({ subscriptionState: state }), ctx)).toEqual({ ok: false, refusal: 'not_active' })
  })
  it('refuses an active state whose expiry is in the past or missing', () => {
    expect(checkSubscription(sub({ lineItems: [{ productId: 'tappy_promax_1m', expiryTime: '2026-11-29T05:00:00Z' }] }), ctx)).toEqual({ ok: false, refusal: 'not_active' })
    expect(checkSubscription(sub({ lineItems: [{ productId: 'tappy_promax_1m' }] }), ctx)).toEqual({ ok: false, refusal: 'not_active' })
  })
  it('🚨 refuses a purchase made for ANOTHER account (the hash is not the caller\'s) and one with no account id at all', () => {
    expect(checkSubscription(sub({ externalAccountIdentifiers: { obfuscatedExternalAccountId: sha(U2) } }), ctx)).toEqual({ ok: false, refusal: 'account_mismatch' })
    expect(checkSubscription(sub({ externalAccountIdentifiers: {} }), ctx)).toEqual({ ok: false, refusal: 'account_mismatch' })
    expect(checkSubscription(sub({ externalAccountIdentifiers: undefined }), ctx)).toEqual({ ok: false, refusal: 'account_mismatch' })
  })
  it('🚨 the product Google reports must be the one the client claimed, and one we sell', () => {
    expect(checkSubscription(sub({ lineItems: [{ productId: 'tappy_coco_3m', expiryTime: '2026-12-30T05:00:00Z' }] }), ctx)).toEqual({ ok: false, refusal: 'product_mismatch' })
    expect(checkSubscription(sub(), { ...ctx, productId: 'tappy_sunny_12m' })).toEqual({ ok: false, refusal: 'unknown_product' })
    expect(checkSubscription(sub(), { ...ctx, productId: 'tappy_pip_1w' })).toEqual({ ok: false, refusal: 'unknown_product' }) // the pack is not a subscription
  })
  it('carries the linked token (an upgrade or resubscribe chain) so the binding stays on the first purchase', () => {
    expect(checkSubscription(sub({ linkedPurchaseToken: 'old-token' }), ctx)).toMatchObject({ ok: true, linkedToken: 'old-token' })
  })
  it('an acknowledged purchase says so', () => {
    expect(checkSubscription(sub({ acknowledgementState: 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED' }), ctx)).toMatchObject({ ok: true, acknowledged: true })
  })
})

describe('checkOneTime (the 7-day pack)', () => {
  const bought = Date.parse('2026-11-29T05:00:00Z')
  const prod = (over: Record<string, unknown> = {}) => ({ purchaseState: 0, purchaseTimeMillis: String(bought), obfuscatedExternalAccountId: sha(U1), acknowledgementState: 0, orderId: 'GPA.9', ...over })
  const ctx = { userId: U1, productId: 'tappy_pip_1w', now: NOW }
  it('the period is the purchase time plus the plan\'s own 7 days, computed here, never "now plus 7 days"', () => {
    const r = checkOneTime(prod(), ctx)
    expect(r).toMatchObject({ ok: true, startsAt: new Date(bought), expiresAt: new Date(bought + 7 * 86_400_000), expired: false, orderId: 'GPA.9', acknowledged: false })
    // a replay later lands on the same end
    expect(checkOneTime(prod(), { ...ctx, now: new Date('2026-12-02T00:00:00Z') })).toMatchObject({ expiresAt: new Date(bought + 7 * 86_400_000) })
  })
  it('an old pack replayed after its 7 days is reported expired (nothing is written for it)', () => {
    expect(checkOneTime(prod(), { ...ctx, now: new Date('2026-12-07T00:00:00Z') })).toMatchObject({ ok: true, expired: true })
  })
  it.each([1, 2, undefined])('only purchaseState 0 (purchased) counts, %s does not', (state) => {
    expect(checkOneTime(prod({ purchaseState: state }), ctx)).toEqual({ ok: false, refusal: 'not_active' })
  })
  it('🚨 another account\'s purchase, a missing account id, a wrong product and a product that is not a one-time one are refused', () => {
    expect(checkOneTime(prod({ obfuscatedExternalAccountId: sha(U2) }), ctx)).toEqual({ ok: false, refusal: 'account_mismatch' })
    expect(checkOneTime(prod({ obfuscatedExternalAccountId: undefined }), ctx)).toEqual({ ok: false, refusal: 'account_mismatch' })
    expect(checkOneTime(prod({ productId: 'tappy_momo_1m' }), ctx)).toEqual({ ok: false, refusal: 'product_mismatch' })
    expect(checkOneTime(prod(), { ...ctx, productId: 'tappy_momo_1m' })).toEqual({ ok: false, refusal: 'unknown_product' })
  })
  it('a purchase without a real purchase time is refused (the end cannot be computed)', () => {
    expect(checkOneTime(prod({ purchaseTimeMillis: undefined }), ctx)).toEqual({ ok: false, refusal: 'not_active' })
    expect(checkOneTime(prod({ purchaseTimeMillis: '0' }), ctx)).toEqual({ ok: false, refusal: 'not_active' })
  })
  it('an acknowledged pack says so', () => {
    expect(checkOneTime(prod({ acknowledgementState: 1 }), ctx)).toMatchObject({ acknowledged: true })
  })
})

describe('keepsLongerOtherPlan', () => {
  const end = (d: string) => new Date(d)
  const row = (over: Record<string, unknown> = {}) => ({ status: 'active', current_period_end: '2027-03-01T00:00:00Z', source: 'web_sepay', stripe_sub_id: 'sepay_1', ...over })
  it('keeps an active plan from another source that outlasts the Google period', () => {
    expect(keepsLongerOtherPlan(row(), end('2026-12-30T00:00:00Z'), 'google_new', NOW)).toBe(true)
    expect(keepsLongerOtherPlan(row({ source: 'apple_iap', stripe_sub_id: 'apple_1' }), end('2026-12-30T00:00:00Z'), 'google_new', NOW)).toBe(true)
  })
  it('never keeps the row of the SAME purchase (a renewal, or a second device), a shorter, expired or inactive one, or no row', () => {
    expect(keepsLongerOtherPlan(row({ source: 'google_play', stripe_sub_id: 'google_abc' }), end('2026-12-30T00:00:00Z'), 'google_abc', NOW)).toBe(false)
    expect(keepsLongerOtherPlan(row({ current_period_end: '2026-12-01T00:00:00Z' }), end('2026-12-30T00:00:00Z'), 'google_new', NOW)).toBe(false)
    expect(keepsLongerOtherPlan(row({ current_period_end: '2026-11-01T00:00:00Z' }), end('2026-12-30T00:00:00Z'), 'google_new', NOW)).toBe(false)
    expect(keepsLongerOtherPlan(row({ status: 'canceled' }), end('2026-12-30T00:00:00Z'), 'google_new', NOW)).toBe(false)
    expect(keepsLongerOtherPlan(null, end('2026-12-30T00:00:00Z'), 'google_new', NOW)).toBe(false)
  })
  it('🚨 2/12/2026: a Google row of ANOTHER purchase that outlasts the incoming one is kept (a 7-day pack must not replace a 3-month Google plan)', () => {
    const plan = row({ source: 'google_play', stripe_sub_id: 'google_planToken' })
    expect(keepsLongerOtherPlan(plan, end('2026-12-30T00:00:00Z'), 'google_packToken', NOW)).toBe(true)
    // ...but a longer incoming period still replaces a shorter existing Google row, and the plan's own renewal is never "another".
    expect(keepsLongerOtherPlan(plan, end('2027-06-30T00:00:00Z'), 'google_packToken', NOW)).toBe(false)
    expect(keepsLongerOtherPlan(plan, end('2026-12-30T00:00:00Z'), 'google_planToken', NOW)).toBe(false)
  })
})

describe('subscriptionStatusFor (what a notification writes)', () => {
  it('maps Google\'s state to our row status and whether the person is entitled', () => {
    expect(subscriptionStatusFor('SUBSCRIPTION_STATE_ACTIVE', true)).toEqual({ status: 'active', entitled: true, cancelAtPeriodEnd: false })
    expect(subscriptionStatusFor('SUBSCRIPTION_STATE_ACTIVE', false)).toEqual({ status: 'active', entitled: true, cancelAtPeriodEnd: true })
    expect(subscriptionStatusFor('SUBSCRIPTION_STATE_IN_GRACE_PERIOD', true)).toEqual({ status: 'active', entitled: true, cancelAtPeriodEnd: false })
    expect(subscriptionStatusFor('SUBSCRIPTION_STATE_CANCELED', false)).toEqual({ status: 'active', entitled: true, cancelAtPeriodEnd: true })
    expect(subscriptionStatusFor('SUBSCRIPTION_STATE_ON_HOLD', true)).toEqual({ status: 'past_due', entitled: false, cancelAtPeriodEnd: false })
    expect(subscriptionStatusFor('SUBSCRIPTION_STATE_PAUSED', true)).toEqual({ status: 'past_due', entitled: false, cancelAtPeriodEnd: false })
    expect(subscriptionStatusFor('SUBSCRIPTION_STATE_EXPIRED', false)).toEqual({ status: 'canceled', entitled: false, cancelAtPeriodEnd: false })
    expect(subscriptionStatusFor(undefined, true)).toEqual({ status: 'canceled', entitled: false, cancelAtPeriodEnd: false })
  })
})
