/**
 * POST /api/iap/apple/verify
 *
 * Called by the iOS client after every successful StoreKit 2 purchase or restore.
 * Validates the transaction via the App Store Server API (independent of the client),
 * then upserts the subscriptions table.
 *
 * If APPLE_IAP_* env vars are not set (e.g. development), falls back to the
 * iOS-provided expiresDate with a logged warning.
 */

import { getRequestUser } from '@/lib/auth/getRequestUser'
import { createAdminClient } from '@/lib/supabase/admin'
import { NextResponse } from 'next/server'
import { isAppleIAPConfigured, isSubscriptionActive, getSubscriptionStatuses } from '@/lib/apple-iap/api'
import { verifyTransactionInfo, JWSVerificationError } from '@/lib/apple-iap/jws'
import { checkAppleTransaction, transactionMismatchKind, missingAccountBinding, APPLE_PRO_PRODUCT_IDS, applePlanForProduct, keepsLongerExternalPlan } from '@/lib/apple-iap/transactionPolicy'
import { type PaidPlanId } from '@/lib/plans/planConfig'
import { applyEntitlement } from '@/lib/payments/grantPlan'
import { isNonRenewingProduct } from '@/lib/apple-iap/nonRenewing'
import { verifyNonRenewing } from './nonRenewing'
import { requestLocale } from '@/lib/i18n/requestLocale'
import { serverMessage } from '@/lib/i18n/serverMessages'

import type { JWSTransaction } from '@/lib/apple-iap/types'

/** The refusal for the server log; a transaction_mismatch also says WHICH check refused (a label, never an id or a token). */
const refusalLabel = (refusal: string, tx: JWSTransaction, opts: { originalTransactionId: string; appAccountToken: string }): string =>
  refusal === 'transaction_mismatch' ? `${refusal} (${transactionMismatchKind(tx, opts) ?? 'unknown'})` : refusal

export async function POST(req: Request) {
  try {
    const { user } = await getRequestUser(req)
    if (!user) return NextResponse.json({ error: 'unauthorized', message: serverMessage('auth.required', requestLocale(req)) }, { status: 401 })

    const body = await req.json()
    const {
      originalTransactionId,
      transactionId,
      expiresDate,   // Unix seconds — fallback only
      productId,
      signedTransactionInfo, // Optional: iOS may send the JWS for server-side verification
    } = body

    if (!originalTransactionId || !productId) {
      return NextResponse.json({ error: 'missing_fields', message: serverMessage('validation.missingFields', requestLocale(req)) }, { status: 400 })
    }
    const initialPlan = applePlanForProduct(productId)
    if (!initialPlan || !APPLE_PRO_PRODUCT_IDS.includes(productId)) {
      console.error('[iap/apple/verify] Unmapped or unauthorized product ID:', productId)
      return NextResponse.json({ error: 'invalid_product', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
    }
    // Apple transaction ids are decimal strings. Anything else is not one, and would otherwise be
    // written into subscriptions.stripe_sub_id as `apple_<whatever was sent>`.
    if (!/^\d{1,32}$/.test(String(originalTransactionId))) {
      return NextResponse.json({ error: 'invalid_transaction', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
    }

    // A non-renewing product (the 7-day Pip pack) has no Apple expiry and no subscription status: its own path.
    if (isNonRenewingProduct(productId)) {
      return await verifyNonRenewing({ req, user, originalTransactionId: String(originalTransactionId), productId, signedTransactionInfo })
    }

    // ── Determine authoritative expiry and verified product ───────────────
    // Entitlement may ONLY be derived from a trusted source: the App Store
    // Server API, or a cryptographically-verified transaction JWS. An unsigned
    // client-provided `expiresDate` is trusted ONLY in development (no Apple
    // creds); in production it is never trusted — otherwise any authenticated
    // client could POST a far-future expiresDate and self-grant Pro.

    const isProd = process.env.NODE_ENV === 'production'
    let isPro = false
    let expiresAt: Date | null = null
    let authoritative = false // true only when the result came from a trusted source
    let verifiedEnv: string = 'Production'
    let verifiedTx: JWSTransaction | null = null

    if (isAppleIAPConfigured()) {
      // Path A: App Store Server API — Apple is the source of truth
      try {
        const statusResponse = await getSubscriptionStatuses(originalTransactionId)
        const allTx = statusResponse.data.flatMap(g => g.lastTransactions)
        const activeTx = allTx.find(tx => tx.status === 1 || tx.status === 4)
        isPro = !!activeTx
        authoritative = true

        if (activeTx && activeTx.signedTransactionInfo) {
          // Verify and decode the transaction JWS for the exact expiry date and product
          try {
            const decoded = await verifyTransactionInfo(activeTx.signedTransactionInfo)
            const refusal = checkAppleTransaction(decoded, {
              originalTransactionId: String(originalTransactionId),
              appAccountToken: user.id,
              expectedProductId: productId,
            })
            if (refusal) {
              console.error('[iap/apple/verify] API signedTransactionInfo refused:', refusalLabel(refusal, decoded, { originalTransactionId: String(originalTransactionId), appAccountToken: user.id }))
              if (refusal === 'product_mismatch' || refusal === 'unknown_product') {
                return NextResponse.json({ error: 'invalid_product', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
              }
              return NextResponse.json({ error: 'invalid_transaction', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
            }
            verifiedTx = decoded
            expiresAt = decoded.expiresDate ? new Date(decoded.expiresDate) : null
            verifiedEnv = decoded.environment || 'Production'
          } catch (err) {
            if (err instanceof JWSVerificationError) {
              console.error('[iap/apple/verify] signedTransactionInfo JWS invalid:', err.message)
              return NextResponse.json({ error: 'invalid_transaction', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
            }
            // Fall through — use active status without pinned expiry
          }
        }

        console.info(
          `[iap/apple/verify] API verified: userId=${user.id} isPro=${isPro} ` +
          `expires=${expiresAt?.toISOString() ?? 'unknown'}`
        )
      } catch (err) {
        // App Store Server API call failed. Do NOT fall back to unsigned client
        // data. We try a client-sent JWS below; if that is also absent we return
        // 503 WITHOUT touching the stored row (avoids wrongly downgrading a
        // paying user on a transient Apple outage, and blocks the self-grant bypass).
        console.error('[iap/apple/verify] App Store API failed:', err)
      }
    } else if (!isProd) {
      // DEV ONLY: no Apple credentials — trust the client-provided expiresDate so
      // local/staging testing works. This branch is never reached in production.
      console.warn('[iap/apple/verify] APPLE_IAP_* not configured — DEV fallback to client data')
      if (typeof expiresDate === 'number') {
        expiresAt = new Date(expiresDate * 1000)
        isPro = expiresAt > new Date()
        authoritative = true
      }
    } else if (!signedTransactionInfo) {
      // Production with no Apple credentials and no client-sent JWS — cannot verify anything. Fail closed.
      console.error('[iap/apple/verify] APPLE_IAP_* not configured in production and no JWS — cannot verify')
      return NextResponse.json({ error: 'not_configured', message: serverMessage('subscription.verifyUnavailable', requestLocale(req)) }, { status: 503 })
    }

    // Cryptographically-verified client JWS is trustworthy in every environment.
    if (!authoritative && signedTransactionInfo) {
      try {
        const decoded = await verifyTransactionInfo(signedTransactionInfo)
        // Security audit 2026-09-30 / H1 / H2: Apple signs every app's transactions, Sandbox ones included,
        // and a made-up originalTransactionId is enough to land here (the API lookup 404s). The
        // JWS must be OUR Pro product, in OUR environment, for the subscription the caller named,
        // and matching the product the caller claimed.
        const refusal = checkAppleTransaction(decoded, {
          originalTransactionId: String(originalTransactionId),
          appAccountToken: user.id,
          expectedProductId: productId,
        })
        if (refusal) {
          console.error('[iap/apple/verify] Client-sent JWS refused:', refusalLabel(refusal, decoded, { originalTransactionId: String(originalTransactionId), appAccountToken: user.id }))
          if (refusal === 'product_mismatch' || refusal === 'unknown_product') {
            return NextResponse.json({ error: 'invalid_product', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
          }
          return NextResponse.json({ error: 'invalid_transaction', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
        }
        verifiedTx = decoded
        verifiedEnv = decoded.environment || 'Production'
        if (decoded.expiresDate) {
          expiresAt = new Date(decoded.expiresDate)
          isPro = expiresAt > new Date()
          authoritative = true
        }
      } catch (err) {
        if (err instanceof JWSVerificationError) {
          console.error('[iap/apple/verify] Client-sent JWS invalid:', err.message)
          return NextResponse.json({ error: 'invalid_transaction', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
        }
      }
    }

    // No trusted result (e.g. transient App Store API outage and no signed JWS):
    // return a retryable error without modifying the stored subscription.
    if (!authoritative) {
      return NextResponse.json({ error: 'verify_unavailable', message: serverMessage('subscription.verifyUnavailable', requestLocale(req)) }, { status: 503 })
    }

    // ── H1: Product ID and plan MUST be derived from verified transaction ──
    const authoritativeProductId = verifiedTx ? verifiedTx.productId : productId
    if (verifiedTx && productId !== verifiedTx.productId) {
      console.error('[iap/apple/verify] Product mismatch:', { client: productId, verified: verifiedTx.productId })
      return NextResponse.json({ error: 'invalid_product', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
    }
    const targetPlan = applePlanForProduct(authoritativeProductId)
    if (!targetPlan || !APPLE_PRO_PRODUCT_IDS.includes(authoritativeProductId)) {
      console.error('[iap/apple/verify] Unmapped or unauthorized authoritative product:', authoritativeProductId)
      return NextResponse.json({ error: 'invalid_product', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
    }

    // ── Upsert subscriptions table ────────────────────────────────────────
    // Writes to `subscriptions` require the service-role client: the table has
    // no user-level RLS write policy (the Stripe webhook likewise writes via the
    // admin client). Using the request-scoped RLS client here would be silently
    // denied and the entitlement would never persist.

    const admin = createAdminClient()
    // One App Store subscription, one TappyAI account (security audit 2026-09-30). Without this, a
    // single real subscriber could POST their originalTransactionId from any number of accounts and
    // every one of them became Pro (300 AI questions/day each). The account that registered it keeps it;
    // and a Production transaction is first registered only with this account's appAccountToken (missingAccountBinding, below).
    const subId = `apple_${originalTransactionId}`
    const { data: holder, error: holderError } = await admin
      .from('subscriptions')
      .select('user_id')
      .eq('stripe_sub_id', subId)
      .neq('user_id', user.id)
      .limit(1)
      .maybeSingle()
    if (holderError) {
      console.error('[iap/apple/verify] ownership lookup failed:', holderError)
      return NextResponse.json({ error: 'verify_unavailable', message: serverMessage('subscription.verifyUnavailable', requestLocale(req)) }, { status: 503 })
    }
    if (holder) {
      console.error('[iap/apple/verify] transaction already bound to another account')
      return NextResponse.json({ error: 'transaction_in_use', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 409 })
    }

    // One row per account: this upsert REPLACES the account's plan. A plan the account already holds from another
    // source (web, manual grant) and that lasts longer than this App Store period must not be replaced or marked
    // expired by a purchase/restore here — the longer period wins and nothing is written (App Review 3.1.3(b)).
    // A later Restore writes the App Store plan once it outlasts the other one.
    const { data: existing, error: existingError } = await admin
      .from('subscriptions')
      .select('plan, status, current_period_end, source, stripe_sub_id')
      .eq('user_id', user.id)
      .maybeSingle()
    if (existingError) {
      console.error('[iap/apple/verify] existing plan lookup failed:', existingError)
      return NextResponse.json({ error: 'verify_unavailable', message: serverMessage('subscription.verifyUnavailable', requestLocale(req)) }, { status: 503 })
    }
    // First registration of a Production transaction must be bound to this account by the purchase's appAccountToken (see missingAccountBinding).
    if (isPro && verifiedTx && missingAccountBinding(verifiedTx, existing?.stripe_sub_id === subId)) {
      console.error('[iap/apple/verify] first registration without appAccountToken refused')
      return NextResponse.json({ error: 'invalid_transaction', message: serverMessage('subscription.invalidTransaction', requestLocale(req)) }, { status: 400 })
    }
    if (keepsLongerExternalPlan(existing, isPro ? expiresAt : null)) {
      console.info(`[iap/apple/verify] kept the account's longer ${existing?.source ?? 'external'} plan; nothing written`)
      return NextResponse.json({
        isPro: true,
        plan: existing?.plan ?? targetPlan,
        currentPeriodEnd: existing?.current_period_end ?? null,
        kept: 'existing_plan',
      })
    }

    if (isPro) {
      try {
        await applyEntitlement(
          {
            userId: user.id,
            plan: targetPlan,
            channel: 'ios',
            externalRef: subId,
            mode: 'extend_to',
            expiresAt,
            note: `apple_iap:${verifiedEnv.toLowerCase()}`,
          },
          admin,
        )
      } catch (ledgerErr) {
        console.warn('[iap/apple/verify] applyEntitlement fallback:', ledgerErr)
      }
    }

    const { error } = await admin
      .from('subscriptions')
      .upsert(
        {
          user_id: user.id,
          stripe_sub_id: subId,
          plan: targetPlan,
          source: 'apple_iap',
          status: isPro ? 'active' : 'expired',
          current_period_end: expiresAt?.toISOString() ?? null,
          cancel_at_period_end: false,
          grant_note: `apple_iap:${verifiedEnv.toLowerCase()}`,
        },
        { onConflict: 'user_id' }
      )

    if (error) {
      console.error('[iap/apple/verify] Upsert error:', error)
      return NextResponse.json({ error: 'sync_failed', message: serverMessage('subscription.syncFailed', requestLocale(req)) }, { status: 500 })
    }

    return NextResponse.json({
      isPro,
      plan: targetPlan,
      currentPeriodEnd: expiresAt?.toISOString() ?? null,
    })
  } catch (e) {
    console.error('[iap/apple/verify] Unexpected error:', e)
    return NextResponse.json({ error: 'server_error', message: serverMessage('server.error', requestLocale(req)) }, { status: 500 })
  }
}
