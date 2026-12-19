/**
 * POST /api/iap/google — the Android app reports a Google Play purchase (Android request 29/11/2026; the Google twin of /api/iap/apple/verify).
 *
 * Body { productId, purchaseToken, orderId? }. Nothing the client says is trusted: Google Play Developer API's own answer, read with the platform's keyless service account, decides the product, the
 * ACCOUNT (the app gave Google the SHA-256 of the user id as obfuscatedAccountId), the state and the period (lib/google-play/policy.ts). Closed (503 not_configured) whenever the Play service account is
 * not configured, in every environment: there is no development fallback to the client's word.
 *
 * One purchase token, one account (409 transaction_in_use); the 7-day pack is one per account for life (409 pip_already_used) and its end is purchase time + 7 days, so a replay adds no time; a plan the
 * account holds from another source that lasts longer is kept (nothing written); a Google outage writes NOTHING (503 verify_unavailable: a paying person is never downgraded by an outage).
 * Answers: 200 { plan, isPro: true, acknowledged, currentPeriodEnd } for a grant; 200 { isPro: false, acknowledged: false } (NO plan) for a purchase that is pending, lapsed or a replayed old pack, so the
 * app never reads it as confirmed. `acknowledged: true` = the server acknowledged it with Google; false = the app does.
 */

import { NextResponse } from 'next/server'
import { getRequestUser } from '@/lib/auth/getRequestUser'
import { createAdminClient } from '@/lib/supabase/admin'
import { applyEntitlement, EntitlementWriteError } from '@/lib/payments/grantPlan'
import { requestLocale } from '@/lib/i18n/requestLocale'
import { serverMessage } from '@/lib/i18n/serverMessages'
import { playClientFromEnv, GooglePlayError, type PlayClient } from '@/lib/google-play/api'
import { checkOneTime, checkSubscription, googlePlanForProduct, isOneTimeProduct, keepsLongerOtherPlan, tokenRef, type GoogleRefusal } from '@/lib/google-play/policy'

type Admin = ReturnType<typeof createAdminClient>
type User = { id: string }

const json = (status: number, error: string, key: string, req: Request) =>
  NextResponse.json({ error, message: serverMessage(key as never, requestLocale(req)) }, { status })
const unavailable = (req: Request) => json(503, 'verify_unavailable', 'subscription.verifyUnavailable', req)

function refusalResponse(refusal: GoogleRefusal, req: Request): Response {
  console.error('[iap/google] purchase refused:', refusal)
  return json(400, refusal === 'unknown_product' || refusal === 'product_mismatch' ? 'invalid_product' : 'invalid_transaction', 'subscription.invalidTransaction', req)
}

function googleFailure(err: unknown, req: Request): Response {
  if (err instanceof GooglePlayError && err.kind === 'invalid') return json(400, 'invalid_transaction', 'subscription.invalidTransaction', req)
  console.error('[iap/google] Google Play unavailable:', err instanceof GooglePlayError ? `${err.kind} ${err.status ?? ''}` : 'unexpected')
  return unavailable(req)
}

export async function POST(req: Request) {
  try {
    const { user } = await getRequestUser(req)
    // Purchases belong to an account: a guest has none to give a plan to.
    if (!user || user.is_anonymous === true) return json(401, 'unauthorized', 'auth.required', req)

    const body = (await req.json().catch(() => null)) as { productId?: unknown; purchaseToken?: unknown } | null
    const productId = body?.productId
    const purchaseToken = body?.purchaseToken
    if (typeof productId !== 'string' || typeof purchaseToken !== 'string' || purchaseToken.length === 0 || purchaseToken.length > 4096) {
      return json(400, 'missing_fields', 'validation.missingFields', req)
    }
    const plan = googlePlanForProduct(productId)
    if (!plan) return json(400, 'invalid_product', 'subscription.invalidTransaction', req)

    const client = playClientFromEnv(req)
    if (!client) return json(503, 'not_configured', 'subscription.verifyUnavailable', req)

    const admin = createAdminClient()
    const o = { req, user: { id: user.id }, productId, purchaseToken, plan, client, admin }
    return isOneTimeProduct(productId) ? await verifyPack(o) : await verifySubscription(o)
  } catch (e) {
    console.error('[iap/google] Unexpected error:', e)
    return json(500, 'server_error', 'server.error', req)
  }
}

interface Ctx { req: Request; user: User; productId: string; purchaseToken: string; plan: NonNullable<ReturnType<typeof googlePlanForProduct>>; client: PlayClient; admin: Admin }

/** One purchase, one account: is this binding already held by ANOTHER account (the row, or the ledger)? 'error' = could not read. */
async function heldByAnother(admin: Admin, ref: string, userId: string): Promise<boolean | 'error'> {
  const [ledger, subs] = await Promise.all([
    admin.from('entitlement_ledger').select('user_id').eq('external_ref', ref).neq('user_id', userId).limit(1),
    admin.from('subscriptions').select('user_id').eq('stripe_sub_id', ref).neq('user_id', userId).limit(1),
  ])
  if (ledger.error || subs.error) return 'error'
  return (ledger.data?.length ?? 0) > 0 || (subs.data?.length ?? 0) > 0
}

async function writeRow(admin: Admin, userId: string, ref: string, plan: string, end: Date, cancelAtPeriodEnd: boolean) {
  return admin.from('subscriptions').upsert(
    { user_id: userId, stripe_sub_id: ref, plan, source: 'google_play', status: 'active', current_period_end: end.toISOString(), cancel_at_period_end: cancelAtPeriodEnd, grant_note: 'google_play' },
    { onConflict: 'user_id' },
  )
}

/** Tries to acknowledge with Google; true when the server did (or it already was). A failure is not fatal: the app acknowledges then. */
async function acknowledge(fn: () => Promise<void>, already: boolean): Promise<boolean> {
  if (already) return true
  try { await fn(); return true } catch { return false }
}

async function verifySubscription(c: Ctx): Promise<Response> {
  const { req, user, productId, purchaseToken, plan, client, admin } = c
  let v2
  try { v2 = await client.getSubscription(purchaseToken) } catch (err) { return googleFailure(err, req) }

  const check = checkSubscription(v2, { userId: user.id, productId })
  if (!check.ok) {
    if (check.refusal === 'not_active') return NextResponse.json({ isPro: false, acknowledged: false })
    return refusalResponse(check.refusal, req)
  }
  // An upgrade / resubscribe chain stays bound to the FIRST purchase token.
  const ref = tokenRef(check.linkedToken ?? purchaseToken)

  const held = await heldByAnother(admin, ref, user.id)
  if (held === 'error') return unavailable(req)
  if (held) return json(409, 'transaction_in_use', 'subscription.invalidTransaction', req)

  const { data: existing, error: existingError } = await admin.from('subscriptions').select('plan, status, current_period_end, source, stripe_sub_id').eq('user_id', user.id).maybeSingle()
  if (existingError) return unavailable(req)
  if (keepsLongerOtherPlan(existing, check.expiresAt, ref)) {
    console.info(`[iap/google] kept the account's longer ${existing?.source ?? 'external'} plan; nothing written`)
    return NextResponse.json({ isPro: true, plan: existing?.plan ?? plan, currentPeriodEnd: existing?.current_period_end ?? null, kept: 'existing_plan', acknowledged: false })
  }

  try {
    await applyEntitlement({ userId: user.id, plan, channel: 'android', externalRef: ref, mode: 'extend_to', expiresAt: check.expiresAt, note: 'google_play' }, admin)
  } catch (ledgerErr) {
    // as on iOS: the row below is what grants access; the ledger is the audit trail
    console.warn('[iap/google] applyEntitlement fallback:', ledgerErr instanceof EntitlementWriteError ? ledgerErr.code : 'unexpected')
  }
  const { error } = await writeRow(admin, user.id, ref, plan, check.expiresAt, !check.autoRenew)
  if (error) {
    console.error('[iap/google] Upsert error:', error.message)
    return json(500, 'sync_failed', 'subscription.syncFailed', req)
  }
  const acknowledged = await acknowledge(() => client.acknowledgeSubscription(productId, purchaseToken), check.acknowledged)
  return NextResponse.json({ plan, isPro: true, acknowledged, currentPeriodEnd: check.expiresAt.toISOString() })
}

async function verifyPack(c: Ctx): Promise<Response> {
  const { req, user, productId, purchaseToken, plan, client, admin } = c
  let purchase
  try { purchase = await client.getProduct(productId, purchaseToken) } catch (err) { return googleFailure(err, req) }

  const check = checkOneTime(purchase, { userId: user.id, productId })
  if (!check.ok) {
    if (check.refusal === 'not_active') return NextResponse.json({ isPro: false, acknowledged: false }) // pending, canceled or without a purchase time
    return refusalResponse(check.refusal, req)
  }
  const ref = tokenRef(purchaseToken)

  const held = await heldByAnother(admin, ref, user.id)
  if (held === 'error') return unavailable(req)
  if (held) return json(409, 'transaction_in_use', 'subscription.invalidTransaction', req)

  // An old pack replayed (reopen the app, Restore): its 7 days are over. Report it, write nothing.
  if (check.expired) return NextResponse.json({ isPro: false, acknowledged: false })

  // Pip is one per account for life, whatever way the first one came (store, web, staff grant). The same token again is not "another".
  const [otherPip, paidPip] = await Promise.all([
    admin.from('entitlement_ledger').select('external_ref').eq('user_id', user.id).eq('plan', 'pip').neq('external_ref', ref).limit(1),
    admin.from('payment_orders').select('id').eq('user_id', user.id).eq('plan', 'pip').eq('status', 'paid').limit(1),
  ])
  if (otherPip.error || paidPip.error) return unavailable(req)
  if ((otherPip.data?.length ?? 0) > 0 || (paidPip.data?.length ?? 0) > 0) return json(409, 'pip_already_used', 'payments.pipUsed', req)

  const { data: existing, error: existingError } = await admin.from('subscriptions').select('plan, status, current_period_end, source, stripe_sub_id').eq('user_id', user.id).maybeSingle()
  if (existingError) return unavailable(req)
  if (keepsLongerOtherPlan(existing, check.expiresAt, ref)) {
    console.info('[iap/google] pack: kept the account\'s longer plan; nothing written')
    return NextResponse.json({ isPro: true, plan: existing?.plan ?? plan, currentPeriodEnd: existing?.current_period_end ?? null, kept: 'existing_plan', acknowledged: false })
  }

  try {
    await applyEntitlement({
      userId: user.id, plan, channel: 'android', externalRef: ref, mode: 'stack', baseAt: check.startsAt,
      seconds: Math.round((check.expiresAt.getTime() - check.startsAt.getTime()) / 1000), expiresAt: check.expiresAt, note: 'google_play',
    }, admin)
  } catch (err) {
    // 23505 = the ledger's one-Pip-per-account unique index: a second Pip landed first.
    if (err instanceof EntitlementWriteError && err.code === '23505') return json(409, 'pip_already_used', 'payments.pipUsed', req)
    console.error('[iap/google] pack entitlement write failed:', err instanceof EntitlementWriteError ? err.code : 'unexpected')
    return unavailable(req)
  }
  const { error } = await writeRow(admin, user.id, ref, plan, check.expiresAt, false)
  if (error) {
    console.error('[iap/google] pack upsert error:', error.message)
    return json(500, 'sync_failed', 'subscription.syncFailed', req)
  }
  const acknowledged = await acknowledge(() => client.acknowledgeProduct(productId, purchaseToken), check.acknowledged)
  return NextResponse.json({ plan, isPro: true, acknowledged, currentPeriodEnd: check.expiresAt.toISOString() })
}
