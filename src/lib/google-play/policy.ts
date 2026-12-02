import { createHash } from 'node:crypto'
import { PLAN_CONFIG, type PaidPlanId } from '@/lib/plans/planConfig'

// ── Google Play purchases: what makes one OURS (Android request 29/11/2026; the Google twin of lib/apple-iap/transactionPolicy.ts) ───────────────────
//
// A Google Play answer proves Google knows the purchase. It does not prove it is a TappyAI purchase for THIS account and THIS product. Everything is decided here from Google's OWN answer,
// never from what the client claims: the product is one we sell (the five Play products below, from the plan table), Google's obfuscated account id is the hash of the caller, the state
// still entitles, and the end of a one-time pack is ours to compute (purchase time + the plan's own length, so a replay never adds time). Pure: no I/O.

/** The Play products we sell, in plan-table order. Milo and Sunny exist in the table but are not sold on Play. */
const SOLD: ReadonlyArray<PaidPlanId> = ['pip', 'momo', 'promax1m', 'coco', 'promax3m']
const BY_PRODUCT: Record<string, PaidPlanId> = Object.fromEntries(SOLD.map((id) => [PLAN_CONFIG[id].storeProductId!, id]))
export const GOOGLE_PLAY_PRODUCT_IDS: readonly string[] = SOLD.map((id) => PLAN_CONFIG[id].storeProductId!)

/** The one-time (not subscription) product: the 7-day pack. */
const ONE_TIME: ReadonlySet<string> = new Set([PLAN_CONFIG.pip.storeProductId!])

export function googlePlanForProduct(productId: string | null | undefined): PaidPlanId | null {
  return typeof productId === 'string' && Object.prototype.hasOwnProperty.call(BY_PRODUCT, productId) ? BY_PRODUCT[productId]! : null
}

export function isOneTimeProduct(productId: string | null | undefined): boolean {
  return typeof productId === 'string' && ONE_TIME.has(productId)
}

const sha256 = (s: string) => createHash('sha256').update(s).digest('hex')

/** The account id the app gives Google (`obfuscatedAccountId`): SHA-256, lowercase hex, of the lowercase Tappy user id. */
export function accountIdFor(userId: string): string {
  return sha256(userId.toLowerCase())
}

/** How a purchase token is bound to an account in our tables: a hash, never the token. */
export function tokenRef(purchaseToken: string): string {
  return `google_${sha256(purchaseToken)}`
}

export type GoogleRefusal = 'unknown_product' | 'product_mismatch' | 'account_mismatch' | 'not_active'

// ── Google's answers (only the fields read here) ─────────────────────────────────────────────────────────────────────────────────────────────────

export interface GoogleSubscriptionV2 {
  subscriptionState?: string
  lineItems?: Array<{ productId?: string; expiryTime?: string; autoRenewingPlan?: { autoRenewEnabled?: boolean } }>
  externalAccountIdentifiers?: { obfuscatedExternalAccountId?: string }
  linkedPurchaseToken?: string
  latestOrderId?: string
  acknowledgementState?: string
}

export interface GoogleProductPurchase {
  purchaseState?: number
  purchaseTimeMillis?: string
  obfuscatedExternalAccountId?: string
  acknowledgementState?: number
  orderId?: string
  productId?: string
}

export type SubscriptionCheck =
  | { ok: true; expiresAt: Date; autoRenew: boolean; acknowledged: boolean; orderId: string | null; linkedToken: string | null; state: string }
  | { ok: false; refusal: GoogleRefusal }

const ENTITLING = new Set(['SUBSCRIPTION_STATE_ACTIVE', 'SUBSCRIPTION_STATE_IN_GRACE_PERIOD', 'SUBSCRIPTION_STATE_CANCELED'])

/**
 * A subscription answer for THIS caller and THIS claimed product. ACTIVE and IN_GRACE_PERIOD entitle; CANCELED entitles only until the expiry Google states (the person paid for that period, a restore
 * after a cancel must not take it away). The account id is REQUIRED and must be the caller's: a purchase made without one cannot be bound to anybody.
 */
export function checkSubscription(v2: GoogleSubscriptionV2, o: { userId: string; productId: string; now?: Date }): SubscriptionCheck {
  const now = o.now ?? new Date()
  if (!googlePlanForProduct(o.productId) || isOneTimeProduct(o.productId)) return { ok: false, refusal: 'unknown_product' }
  const item = v2.lineItems?.find((l) => l.productId === o.productId)
  if (!item) return { ok: false, refusal: 'product_mismatch' }
  if (v2.externalAccountIdentifiers?.obfuscatedExternalAccountId !== accountIdFor(o.userId)) return { ok: false, refusal: 'account_mismatch' }
  const state = v2.subscriptionState ?? ''
  const end = item.expiryTime ? new Date(item.expiryTime) : null
  if (!ENTITLING.has(state) || !end || Number.isNaN(end.getTime()) || end <= now) return { ok: false, refusal: 'not_active' }
  return {
    ok: true, expiresAt: end, autoRenew: item.autoRenewingPlan?.autoRenewEnabled === true,
    acknowledged: v2.acknowledgementState === 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',
    orderId: v2.latestOrderId ?? null, linkedToken: v2.linkedPurchaseToken ?? null, state,
  }
}

export type OneTimeCheck =
  | { ok: true; startsAt: Date; expiresAt: Date; expired: boolean; acknowledged: boolean; orderId: string | null }
  | { ok: false; refusal: GoogleRefusal }

const DAY_MS = 86_400_000

/** The 7-day pack: purchased (state 0), this account, this product; its period is the purchase time plus the plan's own length. */
export function checkOneTime(p: GoogleProductPurchase, o: { userId: string; productId: string; now?: Date }): OneTimeCheck {
  const now = o.now ?? new Date()
  if (!googlePlanForProduct(o.productId) || !isOneTimeProduct(o.productId)) return { ok: false, refusal: 'unknown_product' }
  if (p.productId !== undefined && p.productId !== o.productId) return { ok: false, refusal: 'product_mismatch' }
  if (p.obfuscatedExternalAccountId !== accountIdFor(o.userId)) return { ok: false, refusal: 'account_mismatch' }
  const bought = Number(p.purchaseTimeMillis)
  const days = PLAN_CONFIG.pip.durationDays ?? 0
  if (p.purchaseState !== 0 || !Number.isFinite(bought) || bought <= 0 || days <= 0) return { ok: false, refusal: 'not_active' }
  const expiresAt = new Date(bought + days * DAY_MS)
  return { ok: true, startsAt: new Date(bought), expiresAt, expired: expiresAt <= now, acknowledged: p.acknowledgementState === 1, orderId: p.orderId ?? null }
}

/** The columns `keepsLongerOtherPlan` reads from the account's current `subscriptions` row. */
export interface ExistingPlanRow { status?: string | null; current_period_end?: string | null; source?: string | null; stripe_sub_id?: string | null }

/**
 * True when the account already holds an ACTIVE plan that is NOT the purchase being recorded and that lasts longer than the Google period being recorded: `subscriptions` has one row per account, so
 * recording the Google period would replace it or mark it expired. The row of the SAME purchase (`incomingRef` = the ref the row is stored under: a renewal, a second device) is the normal update and is
 * never kept. A Google row of a DIFFERENT purchase is kept like any other source (2/12/2026: a 7-day pack bought while a 3-month Google plan was active replaced the plan, and the plan's later
 * notifications found no row). Apple's twin keeps a longer plan whatever its source.
 */
export function keepsLongerOtherPlan(existing: ExistingPlanRow | null | undefined, incomingEnd: Date | null, incomingRef: string, now: Date = new Date()): boolean {
  if (!existing || existing.status !== 'active' || !existing.current_period_end) return false
  if (existing.stripe_sub_id === incomingRef) return false
  const end = new Date(existing.current_period_end)
  if (Number.isNaN(end.getTime()) || end <= now) return false
  return incomingEnd === null || end > incomingEnd
}

/** What a notification writes for Google's subscription state. ON_HOLD / PAUSED: no access but not over (billing retry); anything else unknown or finished is canceled. */
export function subscriptionStatusFor(state: string | undefined, autoRenew: boolean): { status: 'active' | 'past_due' | 'canceled'; entitled: boolean; cancelAtPeriodEnd: boolean } {
  if (state === 'SUBSCRIPTION_STATE_ACTIVE' || state === 'SUBSCRIPTION_STATE_IN_GRACE_PERIOD') return { status: 'active', entitled: true, cancelAtPeriodEnd: !autoRenew }
  if (state === 'SUBSCRIPTION_STATE_CANCELED') return { status: 'active', entitled: true, cancelAtPeriodEnd: true }
  if (state === 'SUBSCRIPTION_STATE_ON_HOLD' || state === 'SUBSCRIPTION_STATE_PAUSED') return { status: 'past_due', entitled: false, cancelAtPeriodEnd: false }
  return { status: 'canceled', entitled: false, cancelAtPeriodEnd: false }
}
