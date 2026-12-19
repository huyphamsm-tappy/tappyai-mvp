import { createWifTokenSource, readDeploymentOidcToken } from '@/lib/media/gcpAuth'
import { ANDROIDPUBLISHER_SCOPE, googlePlayPackageName, googlePlayWifConfig } from './config'
import type { GoogleProductPurchase, GoogleSubscriptionV2 } from './policy'

// ── Google Play Developer API (androidpublisher v3), as far as purchases need ───────────────────────────────────────────────────────────────────────
//
// Credential: the keyless impersonation of the dedicated Play service account (config.ts, gcpAuth.createWifTokenSource) with the androidpublisher scope only. Nothing is logged but the status,
// and no error carries the token, the access token or Google's body.
// `invalid` = Google says this token is not a valid, live purchase (400, 404, 410): a verdict on the PURCHASE. `unavailable` = anything else (credentials, quota, outage, a bad body): ours to retry,
// never a verdict, and a caller must not touch a stored row on it.

export class GooglePlayError extends Error {
  readonly kind: 'invalid' | 'unavailable'
  readonly status?: number
  constructor(kind: 'invalid' | 'unavailable', status?: number) {
    super(`google play: ${kind}${status ? ` (HTTP ${status})` : ''}`)
    this.name = 'GooglePlayError'
    this.kind = kind
    this.status = status
  }
}

export interface PlayClient {
  getSubscription(purchaseToken: string): Promise<GoogleSubscriptionV2>
  getProduct(productId: string, purchaseToken: string): Promise<GoogleProductPurchase>
  acknowledgeSubscription(productId: string, purchaseToken: string): Promise<void>
  acknowledgeProduct(productId: string, purchaseToken: string): Promise<void>
}

const API = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications'
const TIMEOUT_MS = 10_000
const PRODUCT_ID = /^[A-Za-z0-9._-]{1,100}$/

export function createPlayClient(o: { getAccessToken: () => Promise<string>; packageName: string; fetchImpl?: typeof fetch; timeoutMs?: number }): PlayClient {
  const doFetch = o.fetchImpl ?? fetch
  const base = `${API}/${encodeURIComponent(o.packageName)}`

  async function call(path: string, method: 'GET' | 'POST'): Promise<unknown> {
    let access: string
    try {
      access = await o.getAccessToken()
    } catch {
      throw new GooglePlayError('unavailable')
    }
    let res: Response
    try {
      res = await doFetch(`${base}${path}`, {
        method,
        headers: { Authorization: `Bearer ${access}`, Accept: 'application/json', ...(method === 'POST' ? { 'Content-Type': 'application/json' } : {}) },
        ...(method === 'POST' ? { body: '{}' } : {}),
        cache: 'no-store',
        signal: AbortSignal.timeout(o.timeoutMs ?? TIMEOUT_MS),
      })
    } catch {
      throw new GooglePlayError('unavailable')
    }
    if (res.status === 400 || res.status === 404 || res.status === 410) throw new GooglePlayError('invalid', res.status)
    if (!res.ok) throw new GooglePlayError('unavailable', res.status)
    try {
      const text = await res.text()
      return text ? JSON.parse(text) : {}
    } catch {
      throw new GooglePlayError('unavailable', res.status)
    }
  }

  const tok = (t: string) => {
    if (typeof t !== 'string' || t.length === 0 || t.length > 4096) throw new GooglePlayError('invalid')
    return encodeURIComponent(t)
  }
  const prod = (p: string) => {
    if (!PRODUCT_ID.test(p)) throw new GooglePlayError('invalid')
    return p
  }

  return {
    getSubscription: async (t) => (await call(`/purchases/subscriptionsv2/tokens/${tok(t)}`, 'GET')) as GoogleSubscriptionV2,
    getProduct: async (p, t) => (await call(`/purchases/products/${prod(p)}/tokens/${tok(t)}`, 'GET')) as GoogleProductPurchase,
    acknowledgeSubscription: async (p, t) => { await call(`/purchases/subscriptions/${prod(p)}/tokens/${tok(t)}:acknowledge`, 'POST') },
    acknowledgeProduct: async (p, t) => { await call(`/purchases/products/${prod(p)}/tokens/${tok(t)}:acknowledge`, 'POST') },
  }
}

/**
 * The client for this deployment, or null when the Play service account is not configured (the routes then answer 503: nothing is verified from the client's word). The token source is built per
 * request, from the invocation's own Vercel OIDC token; building it makes no network call.
 */
export function playClientFromEnv(req: Pick<Request, 'headers'> | null, env: Record<string, string | undefined> = process.env, fetchImpl?: typeof fetch): PlayClient | null {
  const config = googlePlayWifConfig(env)
  if (!config) return null
  return createPlayClient({
    packageName: googlePlayPackageName(env),
    getAccessToken: createWifTokenSource({
      config,
      getOidcToken: () => readDeploymentOidcToken(req, env as NodeJS.ProcessEnv),
      scopes: [ANDROIDPUBLISHER_SCOPE],
      ...(fetchImpl ? { fetchImpl } : {}),
    }),
    ...(fetchImpl ? { fetchImpl } : {}),
  })
}
