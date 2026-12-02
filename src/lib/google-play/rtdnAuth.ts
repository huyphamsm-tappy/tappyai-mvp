import { createRemoteJWKSet, jwtVerify } from 'jose'
import { rtdnConfig } from './config'

// ── Who may push a Real-time developer notification (Pub/Sub push) ──────────────────────────────────────────────────────────────────────────────────
//
// The push subscription is configured with "authentication": Pub/Sub then sends `Authorization: Bearer <OIDC token signed by Google>` for the subscription's service account, with the audience
// we set. We accept a push only when the signature checks against Google's published keys, the audience is OURS (GOOGLE_PLAY_RTDN_AUDIENCE) and the verified email is the push service account
// (GOOGLE_PLAY_RTDN_SERVICE_ACCOUNT_EMAIL). Anything missing refuses: this route moves entitlements and must never answer a stranger.

export type PushAuth = 'ok' | 'not_configured' | 'unauthorized'

const GOOGLE_JWKS = 'https://www.googleapis.com/oauth2/v3/certs'
const GOOGLE_ISSUERS = ['https://accounts.google.com', 'accounts.google.com']
let jwks: ReturnType<typeof createRemoteJWKSet> | null = null

/** Verifies the signature (Google's keys), issuer, expiry and audience; throws on any failure. Returns the claims it checked. */
async function defaultVerifyJwt(token: string, audience: string): Promise<{ email?: unknown; email_verified?: unknown }> {
  jwks ??= createRemoteJWKSet(new URL(GOOGLE_JWKS))
  const { payload } = await jwtVerify(token, jwks, { issuer: GOOGLE_ISSUERS, audience })
  return payload as { email?: unknown; email_verified?: unknown }
}

export async function verifyPubSubPush(
  req: Pick<Request, 'headers'>,
  o: { env?: Record<string, string | undefined>; verifyJwt?: (token: string, audience: string) => Promise<{ email?: unknown; email_verified?: unknown }> } = {},
): Promise<PushAuth> {
  const cfg = rtdnConfig(o.env ?? process.env)
  if (!cfg) return 'not_configured'
  const m = /^Bearer\s+(\S+)$/.exec(req.headers.get('authorization') ?? '')
  if (!m) return 'unauthorized'
  try {
    const claims = await (o.verifyJwt ?? defaultVerifyJwt)(m[1]!, cfg.audience)
    return claims.email === cfg.email && claims.email_verified === true ? 'ok' : 'unauthorized'
  } catch {
    return 'unauthorized'
  }
}
