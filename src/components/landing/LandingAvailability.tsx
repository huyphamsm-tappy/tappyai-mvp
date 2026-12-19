'use client'

import type { LucideIcon } from 'lucide-react'
import { ArrowRight, Globe, Smartphone, TabletSmartphone } from 'lucide-react'
import Link from 'next/link'
import { useTranslation } from '@/lib/i18n/useTranslation'
import { APP_STORE_URL, GOOGLE_PLAY_URL, playBadgeEnabled } from '@/lib/share/storeListing'
import LandingSection from './LandingSection'

// Platform availability. Store links come from the ONE storeListing module the app footer
// also reads, so this page cannot drift from it. A platform whose listing link is switched
// off (env flag) is shown without a link rather than with an invented one.
const PLATFORMS: Array<{ key: 'web' | 'android' | 'ios'; icon: LucideIcon; href: string | null; external: boolean }> = [
  { key: 'web', icon: Globe, href: '/', external: false },
  { key: 'android', icon: Smartphone, href: playBadgeEnabled() ? GOOGLE_PLAY_URL : null, external: true },
  { key: 'ios', icon: TabletSmartphone, href: APP_STORE_URL, external: true },
]

const CTA_CLASS =
  'mt-5 inline-flex items-center gap-2 rounded-full bg-interactive px-5 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-interactive-hover'

export default function LandingAvailability() {
  const { t } = useTranslation()

  return (
    <LandingSection
      id="availability"
      titleKey="landing.avail.title"
      introKey="landing.avail.intro"
      tone="raised"
    >
      <ul className="mt-10 grid gap-5 md:grid-cols-3">
        {PLATFORMS.map(({ key, icon: Icon, href, external }) => (
          <li key={key} className="flex flex-col rounded-3xl border border-white/10 bg-gray-950/60 p-5 sm:p-6">
            <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-primary-500/15 text-primary-400">
              <Icon size={22} aria-hidden="true" />
            </div>
            <h3 className="mt-4 text-fluid-h3 font-semibold">{t(`landing.avail.${key}.title`)}</h3>
            <p className="mt-2 flex-1 text-sm leading-relaxed text-gray-400">{t(`landing.avail.${key}.desc`)}</p>
            {href &&
              (external ? (
                <a href={href} target="_blank" rel="noopener noreferrer" className={CTA_CLASS}>
                  {t(`landing.avail.${key}.cta`)}
                  <ArrowRight size={16} aria-hidden="true" />
                </a>
              ) : (
                <Link href={href} className={CTA_CLASS}>
                  {t(`landing.avail.${key}.cta`)}
                  <ArrowRight size={16} aria-hidden="true" />
                </Link>
              ))}
          </li>
        ))}
      </ul>
      <Link
        href="/subscription"
        className="mt-8 inline-flex items-center gap-2 text-sm font-semibold text-link hover:underline"
      >
        {t('landing.avail.pricing')}
        <ArrowRight size={16} aria-hidden="true" />
      </Link>
    </LandingSection>
  )
}
