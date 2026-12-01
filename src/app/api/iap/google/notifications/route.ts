/**
 * POST /api/iap/google/notifications — Google Play Real-time developer notifications (RTDN), pushed by a Pub/Sub subscription (Android request 29/11/2026; the Google twin of
 * /api/iap/apple/notifications). Configure: Play Console → Monetization setup → Real-time developer notifications → the Pub/Sub topic; a PUSH subscription to this URL with authentication
 * (service account GOOGLE_PLAY_RTDN_SERVICE_ACCOUNT_EMAIL, audience GOOGLE_PLAY_RTDN_AUDIENCE).
 *
 * The push is authenticated (lib/google-play/rtdnAuth.ts). The payload is only a POINTER: for a subscription event the state is ALWAYS re-read from Google (never from the message), the account row
 * is found by the hashed purchase token (tokenRef), and the row Google's own answer describes is written. A purchase Google voided (refund, chargeback) removes the access. Unknown tokens, other apps'
 * packages, test and unhandled messages answer 200 so Pub/Sub does not retry them; a Google outage or a failed write answers 500 so it does.
 */

import { NextResponse } from 'next/server'
import { createAdminClient } from '@/lib/supabase/admin'
import { requestLocale } from '@/lib/i18n/requestLocale'
import { serverMessage } from '@/lib/i18n/serverMessages'
import { applyEntitlement } from '@/lib/payments/grantPlan'
import { verifyPubSubPush } from '@/lib/google-play/rtdnAuth'
import { playClientFromEnv, GooglePlayError, type PlayClient } from '@/lib/google-play/api'
import { googlePlayPackageName } from '@/lib/google-play/config'
import { accountIdFor, googlePlanForProduct, subscriptionStatusFor, tokenRef, type GoogleSubscriptionV2 } from '@/lib/google-play/policy'

type Admin = ReturnType<typeof createAdminClient>
const ok = (extra: Record<string, unknown> = {}) => NextResponse.json({ ok: true, ...extra })

interface Rtdn {
  packageName?: string
  eventTimeMillis?: string
  testNotification?: unknown
  subscriptionNotification?: { notificationType?: number; purchaseToken?: string; subscriptionId?: string }
  voidedPurchaseNotification?: { purchaseToken?: string; orderId?: string; productType?: number }
}

export async function POST(req: Request) {
  const auth = await verifyPubSubPush(req)
  if (auth === 'not_configured') return NextResponse.json({ error: 'not_configured', message: serverMessage('subscription.verifyUnavailable', requestLocale(req)) }, { status: 503 })
  if (auth !== 'ok') return NextResponse.json({ error: 'unauthorized', message: serverMessage('auth.required', requestLocale(req)) }, { status: 401 })

  let note: Rtdn
  try {
    const body = (await req.json()) as { message?: { data?: string } }
    note = JSON.parse(Buffer.from(String(body?.message?.data ?? ''), 'base64').toString('utf8')) as Rtdn
    if (!note || typeof note !== 'object') throw new Error('not an object')
  } catch {
    // authenticated but not a message we can read: retrying the same bytes cannot help
    return ok({ ignored: 'bad_message' })
  }
  if (note.packageName !== googlePlayPackageName()) return ok({ ignored: 'other_package' })
  if (note.testNotification) return ok({ test: true })

  const sub = note.subscriptionNotification
  const voided = note.voidedPurchaseNotification
  if (!sub?.purchaseToken && !voided?.purchaseToken) return ok({ ignored: 'unhandled' })

  const client = playClientFromEnv(req)
  if (!client) return NextResponse.json({ error: 'not_configured', message: serverMessage('subscription.verifyUnavailable', requestLocale(req)) }, { status: 503 })
  const admin = createAdminClient()
  try {
    if (voided?.purchaseToken) return await handleVoided(admin, voided.purchaseToken, voided.orderId)
    return await handleSubscription(admin, client, sub!.purchaseToken!, note.eventTimeMillis, sub!.notificationType)
  } catch (err) {
    console.error('[iap/google/notifications] handler error:', err instanceof GooglePlayError ? `${err.kind} ${err.status ?? ''}` : err instanceof Error ? err.message : 'unexpected')
    return NextResponse.json({ error: 'server_error', message: serverMessage('server.error', requestLocale(req)) }, { status: 500 })
  }
}

async function findRow(admin: Admin, ref: string): Promise<{ user_id: string; stripe_sub_id: string } | null> {
  const { data, error } = await admin.from('subscriptions').select('user_id, stripe_sub_id').eq('stripe_sub_id', ref).maybeSingle()
  if (error) throw new Error('row lookup failed')
  return (data as { user_id: string; stripe_sub_id: string } | null) ?? null
}

async function update(admin: Admin, ref: string, patch: Record<string, unknown>) {
  const { error } = await admin.from('subscriptions').update(patch).eq('stripe_sub_id', ref)
  if (error) throw new Error('row update failed')
}

async function handleSubscription(admin: Admin, client: PlayClient, token: string, eventTime: string | undefined, type: number | undefined): Promise<Response> {
  // The state is Google's, read now. A token Google does not know cannot be helped by a retry (200); an outage can (500).
  let v2: GoogleSubscriptionV2
  try {
    v2 = await client.getSubscription(token)
  } catch (err) {
    if (err instanceof GooglePlayError && err.kind === 'invalid') return ok({ ignored: 'invalid_token' })
    throw err
  }
  // An upgrade / resubscribe chain is bound to the FIRST token; look there first, then at this one.
  const row = (v2.linkedPurchaseToken ? await findRow(admin, tokenRef(v2.linkedPurchaseToken)) : null) ?? await findRow(admin, tokenRef(token))
  if (!row) {
    // not purchased through POST /api/iap/google yet: that route creates the row at the person's first sync
    console.warn('[iap/google/notifications] no row for this token (type=' + String(type) + ')')
    return ok({ ignored: 'no_row' })
  }
  if (v2.externalAccountIdentifiers?.obfuscatedExternalAccountId !== accountIdFor(row.user_id)) {
    console.error('[iap/google/notifications] the purchase is not the row\'s account; left alone')
    return ok({ ignored: 'account_mismatch' })
  }
  const item = v2.lineItems?.[0]
  const plan = googlePlanForProduct(item?.productId)
  const end = item?.expiryTime ? new Date(item.expiryTime) : null
  const st = subscriptionStatusFor(v2.subscriptionState, item?.autoRenewingPlan?.autoRenewEnabled === true)

  if (st.entitled && plan && end && !Number.isNaN(end.getTime()) && end > new Date()) {
    try {
      await applyEntitlement({ userId: row.user_id, plan, channel: 'android', externalRef: `${row.stripe_sub_id}:${v2.latestOrderId ?? `${type ?? 'n'}-${eventTime ?? ''}`}`, mode: 'extend_to', expiresAt: end, note: 'google_play:rtdn' }, admin)
    } catch (ledgerErr) {
      console.warn('[iap/google/notifications] applyEntitlement fallback:', ledgerErr instanceof Error ? ledgerErr.name : 'unexpected')
    }
    await update(admin, row.stripe_sub_id, { plan, status: 'active', current_period_end: end.toISOString(), cancel_at_period_end: st.cancelAtPeriodEnd, grant_note: 'google_play:rtdn' })
    return ok()
  }
  // on hold / paused / expired: no access. The period end is Google's stated expiry when it has one.
  await update(admin, row.stripe_sub_id, { status: st.status === 'active' ? 'canceled' : st.status, cancel_at_period_end: false, ...(end && !Number.isNaN(end.getTime()) ? { current_period_end: end.toISOString() } : {}), grant_note: 'google_play:rtdn' })
  return ok()
}

async function handleVoided(admin: Admin, token: string, orderId: string | undefined): Promise<Response> {
  const ref = tokenRef(token)
  const row = await findRow(admin, ref)
  if (!row) return ok({ ignored: 'no_row' })
  try {
    await applyEntitlement({ userId: row.user_id, plan: null, channel: 'android', externalRef: `${ref}:void:${orderId ?? 'v'}`, mode: 'revoke_store', expiresAt: new Date(), note: 'google_play:voided' }, admin)
  } catch (ledgerErr) {
    console.warn('[iap/google/notifications] applyEntitlement refund fallback:', ledgerErr instanceof Error ? ledgerErr.name : 'unexpected')
  }
  await update(admin, ref, { status: 'canceled', current_period_end: new Date().toISOString(), cancel_at_period_end: false, grant_note: 'google_play:voided' })
  return ok()
}
