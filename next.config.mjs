import { execSync } from 'node:child_process'
import { assertNotProduction } from './scripts/prodEnvGuard.mjs'
import { addVideoCdnHost } from './scripts/videoCdnCsp.mjs'

// ── Environment identity + production-DB startup guard (consolidation 2026-09-24) ──
// Prevents the "UAT'd the wrong worktree on the production database" class of bug.
function gitInfo() {
  try {
    return {
      sha: execSync('git rev-parse --short HEAD', { encoding: 'utf8' }).trim(),
      branch: execSync('git rev-parse --abbrev-ref HEAD', { encoding: 'utf8' }).trim(),
    }
  } catch { return { sha: 'unknown', branch: 'unknown' } }
}
const GIT = gitInfo()
const WORKTREE = process.cwd()
// Refuse `next dev`, `next build` AND `next start` when anything — a process env value or any env
// file Next loads (.env.production.local included) — points at the PRODUCTION Supabase project.
// Only a real Vercel build is exempt. The override is loud on every start. See prodEnvGuard.mjs.
const NEXT_COMMAND = (process.argv.find((a) => ['dev', 'build', 'start'].includes(a))) || 'unknown'
assertNotProduction({ command: NEXT_COMMAND })

// The host of THIS deployment's own Supabase project (for next/image's allow-list); null when the URL is not set or not parseable. 🔑 Same rule as supabaseImageHost() in src/lib/media/imageHosts.ts.
const SUPABASE_IMAGE_HOST = (() => {
  try { return new URL(process.env.NEXT_PUBLIC_SUPABASE_URL ?? '').hostname || null } catch { return null }
})()

/** @type {import('next').NextConfig} */
const nextConfig = {
  // Security audit 04/11 (W-11): no `X-Powered-By: Next.js` header.
  poweredByHeader: false,
  // Build gates ENFORCED: production builds fail on TypeScript or ESLint errors.
  // (Previously both were disabled via ignoreBuildErrors/ignoreDuringBuilds,
  // which let type/lint regressions reach production unchecked.)
  experimental: {
    // By default Next.js keeps dynamic-page RSC payloads in the Router Cache
    // (client-side in-memory) for 30 seconds. Back navigation within that window
    // serves the stale snapshot instead of re-fetching from the server.
    // For a chat app this causes conversations to appear empty: the snapshot was
    // taken before the user chatted, so savedMessages is outdated.
    // Setting dynamic to 0 forces every navigation (including Back) to re-fetch.
    staleTimes: { dynamic: 0 },
  },
  // Explore video download: the watermark/overlay renderer reads its bundled font and logo with fs, which the file tracer cannot see, so the files are listed for the routes
  // that render text. Without it the font is missing in the serverless bundle and the render fails closed. (Next 15: top-level option; Next 14.2 kept it under `experimental`.)
  outputFileTracingIncludes: {
    '/api/video/uploads/[id]/download': ['./src/lib/media/video/overlay/fonts/**', './src/lib/media/video/overlay/assets/**'],
  },
  // Bake the deploy's commit SHA into the client bundle so a running tab can
  // tell when a newer version has shipped and reload itself (see VersionWatcher).
  // Fixes the recurring "iPhone Safari keeps showing an old cached build" issue.
  env: {
    NEXT_PUBLIC_BUILD_ID: process.env.VERCEL_GIT_COMMIT_SHA || 'dev',
    // Dev-only identity for the DevEnvBadge. These are read only inside a
    // `process.env.NODE_ENV === 'development'` branch, so they are tree-shaken
    // out of a production build (see DevEnvBadge + layout gate).
    NEXT_PUBLIC_DEV_GIT_SHA: GIT.sha,
    NEXT_PUBLIC_DEV_GIT_BRANCH: GIT.branch,
    NEXT_PUBLIC_DEV_WORKTREE: WORKTREE,
  },
  images: {
    // 4/12/2026 (security audit; Next 14 has open image-optimizer advisories): AVIF and SVG are the formats those advisories concern. Both are already off by default; they are pinned off here so a later
    // edit cannot switch them on by accident.
    formats: ['image/webp'],
    dangerouslyAllowSVG: false,
    remotePatterns: [
      { protocol: 'https', hostname: 'lh3.googleusercontent.com' },
      // Our OWN Supabase project only: `*.supabase.co` let anybody's project be fetched and re-encoded by our optimizer. The wildcard stays only as the fallback when the URL is not set at build time.
      { protocol: 'https', hostname: SUPABASE_IMAGE_HOST ?? '*.supabase.co' },
      { protocol: 'https', hostname: '*.public.blob.vercel-storage.com' },
      // Cloud Storage media bridge. Without this next/image 400s on every image
      // written after MEDIA_PROVIDER is switched to gcs.
      { protocol: 'https', hostname: 'storage.googleapis.com' },
      // Music-library cover art hotlinked from Jamendo (CC-BY tracks) — without
      // this the next/image optimizer 400s and the covers render broken.
      { protocol: 'https', hostname: '*.jamendo.com' },
      // Zalo profile photos. A Zalo sign-in stores the avatar Zalo gives us
      // (graph.zalo.me → picture.data.url), which is served from Zalo's own CDN:
      // s120-ava-talk.zadn.vn, photo-talk-cdn.zadn.vn, and other shards. Missing
      // here, the optimizer answered 400 for every Zalo user and their avatar was
      // a broken image on every screen — measured on production 53052c9. Google's
      // host was already listed, which is why only Zalo sign-ins were affected.
      { protocol: 'https', hostname: '*.zadn.vn' },
    ],
  },
  async headers() {
    // Content-Security-Policy. Tuned to exactly what the app loads:
    //   scripts  — self + PostHog + GA4's gtag.js (googletagmanager.com);
    //              'unsafe-inline' for Next's bootstrap inline scripts (no nonce
    //              pipeline, so inline can't be dropped yet). The SuperTux WASM game, and with
    //              it 'wasm-unsafe-eval', was removed on 04/11/2026.
    //   styles   — self + Google Fonts CSS; 'unsafe-inline' for Tailwind's
    //              inline style props (animationDelay, etc.).
    //   img/media— any https + data/blob (place photos come from many CDNs;
    //              review video/music from Blob/Supabase).
    //   connect  — Supabase (REST + realtime wss), PostHog, GA4 collect
    //              endpoints (*.google-analytics.com incl. the regional
    //              region1.* host, *.analytics.google.com, and
    //              googletagmanager.com for gtag's own config fetch), Nominatim geocode,
    //              Zalo profile graph (graph.zalo.me/v2.0/me — the client-side
    //              fetch in /auth/zalo-finish; Zalo returns profile only to VN IPs),
    //              Vercel vitals, and Cloud Storage (the browser PUTs review
    //              video/audio/deal images straight to a resumable upload
    //              session URI); everything else is same-origin /api.
    //   frame    — self + YouTube video embeds. Stripe checkout is a
    //              full-page redirect, so it needs no frame/script entry.
    //   frame-ancestors 'self' — clickjacking guard (supersedes X-Frame-Options).
    // Next's Fast Refresh runtime (react-refresh) compiles modules with eval(),
    // so `next dev` needs 'unsafe-eval' — without it the CSP throws an EvalError
    // inside main-app.js, the client bundle never boots, and NOTHING hydrates:
    // every page renders its server HTML and then sits there dead (no effects, no
    // data fetching, no navigation). That made local verification impossible and
    // was misread as "Supabase hangs in dev". Production is untouched: this is
    // gated on the dev server only, where react-refresh is the sole eval() user.
    const isDev = process.env.NODE_ENV !== 'production'
    const scriptSrc = [
      "script-src 'self' 'unsafe-inline'",
      isDev ? "'unsafe-eval'" : '',
      'https://us.i.posthog.com https://us-assets.i.posthog.com',
      'https://www.googletagmanager.com',
    ].filter(Boolean).join(' ')

    const csp = [
      "default-src 'self'",
      "base-uri 'self'",
      "object-src 'none'",
      "form-action 'self'",
      "frame-ancestors 'self'",
      scriptSrc,
      // Security audit 04/11 (W-05): no inline EVENT-HANDLER attribute (onclick=, onerror=, ...) runs, whatever gets into the markup. Inline <script>
      // blocks are still allowed (Next's bootstrap), so this costs no static caching. Browsers that do not know the directive ignore it.
      "script-src-attr 'none'",
      "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
      "font-src 'self' data: https://fonts.gstatic.com",
      // Explore video: the CDN host (VIDEO_CDN_HOST, no default) is added to img/media/connect ONLY when that variable is set; unset, these three are exactly as they were.
      // hls.js fetches the playlists and segments with XHR (the connect directive below) and plays them through a blob: MediaSource.
      addVideoCdnHost("img-src 'self' data: blob: https:", process.env),
      addVideoCdnHost("media-src 'self' data: blob: https:", process.env),
      // Blob hosts: *.public.blob.vercel-storage.com / blob.vercel-storage.com are
      // the STORAGE hosts — they serve blobs for playback/display. They are NOT
      // where uploads go. @vercel/blob/client PUTs the file to its API host,
      // https://vercel.com/api/blob (defaultVercelBlobApiUrl in the SDK), so that
      // host must be listed too or the browser refuses every upload. Omitting it
      // killed all video/audio uploads for two weeks: the refusal surfaces as
      // "TypeError: Failed to fetch", which the SDK classifies as a retryable
      // network error and retries 10x with backoff, so the UI hung on "Đang tải
      // clip lên" instead of showing an error. Playback kept working (storage
      // hosts were allowed), which is what hid the breakage.
      addVideoCdnHost("connect-src 'self' https://*.supabase.co wss://*.supabase.co https://us.i.posthog.com https://us-assets.i.posthog.com https://*.google-analytics.com https://*.analytics.google.com https://www.googletagmanager.com https://nominatim.openstreetmap.org https://graph.zalo.me https://vitals.vercel-insights.com https://*.public.blob.vercel-storage.com https://blob.vercel-storage.com https://vercel.com https://storage.googleapis.com", process.env),
      "frame-src 'self' https://www.youtube.com",
      "worker-src 'self' blob:",
      "manifest-src 'self'",
      "upgrade-insecure-requests",
    ].join('; ')

    // Security audit 04/11 (W-05, Owner approved): a REPORT-ONLY trial of the same policy with scripts WITHOUT 'unsafe-inline'. The browser
    // blocks nothing for it; it POSTs what it would have blocked to /api/csp-report (logged as tappyai_csp_violation, one line per distinct
    // violation). The list of inline scripts that appears there is exactly the work needed before the real policy can drop 'unsafe-inline'
    // (nonces for Next's bootstrap scripts, and the inline image onerror handler in the chat markdown).
    // `upgrade-insecure-requests` is not valid in a report-only policy, so it is left out of this copy.
    const cspReportOnly = [
      ...csp.split('; ').filter((d) => d !== 'upgrade-insecure-requests' && d !== scriptSrc),
      scriptSrc.replace(" 'unsafe-inline'", ''),
      'report-uri /api/csp-report',
    ].join('; ')

    // Baseline security headers applied to every route.
    const securityHeaders = [
      { key: 'Content-Security-Policy', value: csp },
      { key: 'Content-Security-Policy-Report-Only', value: cspReportOnly },
      { key: 'X-Content-Type-Options', value: 'nosniff' },
      { key: 'X-Frame-Options', value: 'SAMEORIGIN' },
      { key: 'Referrer-Policy', value: 'strict-origin-when-cross-origin' },
      // Camera (OCR), mic (voice), geolocation ("tìm quanh đây") are used by the
      // app itself; allow same-origin only and deny the rest by default.
      { key: 'Permissions-Policy', value: 'camera=(self), microphone=(self), geolocation=(self), browsing-topics=()' },
      // HSTS — Vercel serves HTTPS everywhere; pin it for 2 years.
      { key: 'Strict-Transport-Security', value: 'max-age=63072000; includeSubDomains; preload' },
    ]
    return [
      { source: '/:path*', headers: securityHeaders },
      {
        // Tappy Business order tracking. The catch-all above sets
        // `strict-origin-when-cross-origin`, which would still send this
        // origin — and the tracking token is in the page URL. A later rule
        // wins for a duplicate key, so this narrows it to `no-referrer` for
        // the one path where the URL itself is a bearer credential. The route
        // handler sets the same headers; this is the belt to that pair of
        // braces, because a config header cannot be forgotten in a refactor.
        source: '/api/public/business/orders/track',
        headers: [
          { key: 'Referrer-Policy', value: 'no-referrer' },
          { key: 'X-Robots-Tag', value: 'noindex, nofollow' },
        ],
      },
    ]
  },
  async redirects() {
    // Each legal document has exactly one implementation, at /privacy and
    // /terms. The /profile/* routes used to render their own separate copies,
    // and the in-app Settings menu linked to those — so signed-in users kept
    // reading stale text after the canonical pages were updated, and the
    // document users saw could silently disagree with the one published to the
    // Google Play Console.
    //
    // These redirects live here rather than in a page component because an App
    // Router page cannot produce a permanent redirect: permanentRedirect() in a
    // page returns HTTP 200 carrying <meta http-equiv="refresh">, and marking
    // the route `dynamic = 'force-dynamic'` does not change that — the response
    // is already streaming when the redirect is thrown. Crawlers and non-JS
    // clients would receive a contentless 200 for a legal document.
    // next.config redirects are evaluated before the filesystem route, so no
    // page renders and the status is a real 308.
    //
    // Kept permanently: bookmarks, in-app deep links and anything already
    // indexed still resolve, and crawlers are told where each document lives.
    return [
      { source: '/profile/privacy', destination: '/privacy', permanent: true },
      { source: '/profile/terms', destination: '/terms', permanent: true },
    ]
  },
}

export default nextConfig
