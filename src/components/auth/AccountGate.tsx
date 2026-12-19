'use client'

import Link from 'next/link'
import { usePathname } from 'next/navigation'
import { Lock } from 'lucide-react'
import { useAuthStatus } from '@/hooks/useAuthStatus'
import { useTranslation } from '@/lib/i18n/useTranslation'
import { loginPathFor } from '@/lib/auth/returnTo'

// Owner 28/11/2026: everything except the chat with Tappy needs an account; without one a visitor may look, not use.
// For a tool that runs entirely in the browser (nothing to refuse on the server) this wraps the page: a visitor sees it, inert, under a sign-in banner;
// a member gets the page untouched. While the session is still being read nothing is locked, so a member never sees a flash of the banner.
// Server-backed features do not rely on this: their API refuses a visitor (src/lib/auth/accountRequired.ts).
export default function AccountGate({ children }: { children: React.ReactNode }) {
  const status = useAuthStatus()
  const pathname = usePathname()
  const { t } = useTranslation()
  if (status !== 'visitor') return <>{children}</>
  // React 19 types `inert` as a boolean and renders `inert=""` for true; an empty-string value (what React 18 needed) is FALSE in React 19 and would leave the gated tool usable.
  return (
    <div>
      <div
        data-testid="account-gate-banner"
        role="status"
        className="mx-auto mb-3 flex max-w-3xl flex-wrap items-center justify-between gap-3 rounded-2xl border border-amber-400/50 bg-amber-50 px-4 py-3 text-sm text-gray-900 dark:bg-amber-500/10 dark:text-white"
      >
        <span className="inline-flex items-center gap-2"><Lock size={16} aria-hidden="true" />{t('v3.gate.banner')}</span>
        <Link href={loginPathFor(pathname || '/')} className="rounded-full bg-[#007AFF] px-4 py-1.5 font-semibold text-white">{t('v3.gate.cta')}</Link>
      </div>
      <div data-testid="account-gate-content" aria-disabled="true" className="pointer-events-none select-none opacity-60" inert>{children}</div>
    </div>
  )
}
