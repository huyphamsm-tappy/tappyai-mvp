'use client'

import Link from 'next/link'
import { useTranslation } from '@/lib/i18n/useTranslation'
import { CATEGORIES } from '@/lib/utils'
import { SUPPORT_EMAIL } from '@/components/landing/config'
import PublicFooter from '@/components/discovery/PublicFooter'

// The /about content, in the visitor's language. A client component on
// purpose and still fully server-rendered: during SSR `useTranslation` reports
// the product locale (vi), so a crawler receives the complete Vietnamese page;
// after hydration the store reconciles to the stored locale. Same pattern as
// the discovery hubs (HubBody). Every string is an `about.*` dictionary key.
//
// Positioning (owner, 19/12/2026): a Vietnam-first Personal AI Agent, not a venue finder.
// Access (owner, 19/12/2026): a visitor without an account gets chat only (5 questions a day);
// every other feature needs an account — the cards say so. Partners named: Vexere, Agoda, Lazada.

const GROUPS = [
  { id: 'g1', href: '/chat', account: false },
  { id: 'g2', href: '/planner', account: true },
  { id: 'g3', href: '/reviews', account: true },
  { id: 'g4', href: '/tools', account: true },
  { id: 'g5', href: '/deals', account: true },
] as const

const STEPS = ['step1', 'step2', 'step3', 'step4'] as const

export default function AboutBody() {
  const { t } = useTranslation()
  return (
    <>
      <header className="border-b border-gray-100 dark:border-gray-800">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-x-6 gap-y-2 px-4 py-3">
          <Link href="/" className="text-lg font-bold">TappyAI</Link>
          <nav aria-label={t('hub.ui.domainsNav')} className="flex flex-wrap gap-x-4 gap-y-1 text-sm text-gray-600 dark:text-gray-300">
            <Link href="/chat">{t('about.navAgent')}</Link>
            <Link href="/reviews">{t('about.navExplore')}</Link>
            <Link href="/scam-shield">{t('about.navScam')}</Link>
            <Link href="/how-to-use">{t('about.navGuide')}</Link>
          </nav>
        </div>
      </header>

      <article className="mx-auto max-w-5xl px-4 pb-4">
        <section className="py-10 sm:py-14">
          <h1 className="text-3xl font-bold leading-tight sm:text-5xl">{t('about.h1')}</h1>
          <p className="mt-3 text-lg font-semibold text-interactive sm:text-xl">{t('about.tagline')}</p>
          <p className="mt-4 max-w-3xl text-base leading-relaxed text-gray-700 dark:text-gray-300">{t('about.intro')}</p>
          <div className="mt-6 flex flex-wrap gap-3">
            <Link href="/chat" className="inline-block rounded-2xl bg-interactive px-6 py-3 font-semibold text-white">
              {t('about.cta')}
            </Link>
            <a href="#features" className="inline-block rounded-2xl border border-gray-300 px-6 py-3 font-semibold dark:border-gray-700">
              {t('about.ctaFeatures')}
            </a>
          </div>
          <p className="mt-3 text-sm text-gray-500 dark:text-gray-400">{t('about.heroNote')}</p>
        </section>

        <section id="features" className="py-6">
          <h2 className="text-2xl font-bold">{t('about.whatTitle')}</h2>
          <ul className="mt-5 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {GROUPS.map((g) => (
              <li key={g.id} className="flex flex-col rounded-2xl border border-gray-200 p-5 dark:border-gray-800">
                <h3 className="text-lg font-semibold">{t(`about.${g.id}Title`)}</h3>
                {g.account ? (
                  <span className="mt-1 w-fit rounded-full bg-gray-100 px-2.5 py-0.5 text-xs font-medium text-gray-600 dark:bg-gray-800 dark:text-gray-300">
                    {t('about.needAccount')}
                  </span>
                ) : null}
                <p className="mt-2 flex-1 text-sm leading-relaxed text-gray-700 dark:text-gray-300">{t(`about.${g.id}Body`)}</p>
                {g.id === 'g2' ? (
                  <span className="mt-3 flex flex-wrap gap-x-3 gap-y-1 text-sm">
                    {CATEGORIES.map((c) => (
                      <Link key={c.id} href={`/${c.id}`} className="underline">{c.emoji} {t(`tag.${c.id}`)}</Link>
                    ))}
                  </span>
                ) : null}
                <Link href={g.href} className="mt-4 inline-block w-fit rounded-xl bg-interactive px-4 py-2 text-sm font-semibold text-white">
                  {t(`about.${g.id}Cta`)}
                </Link>
              </li>
            ))}
          </ul>
        </section>

        <section className="py-10">
          <h2 className="text-2xl font-bold">{t('about.stepsTitle')}</h2>
          <ol className="mt-5 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {STEPS.map((s, i) => (
              <li key={s} className="rounded-2xl bg-gray-50 p-5 dark:bg-gray-900">
                <span className="text-sm font-bold text-interactive">{String(i + 1).padStart(2, '0')}</span>
                <h3 className="mt-1 text-base font-semibold">{t(`about.${s}Title`)}</h3>
                <p className="mt-1 text-sm text-gray-700 dark:text-gray-300">{t(`about.${s}Body`)}</p>
              </li>
            ))}
          </ol>
          <p className="mt-4 text-sm text-gray-500 dark:text-gray-400">{t('about.stepsNote')}</p>
        </section>

        <section className="py-6">
          <h2 className="text-2xl font-bold">{t('about.howTitle')}</h2>
          <ul className="mt-3 list-disc space-y-2 pl-5 text-sm text-gray-700 dark:text-gray-300">
            <li>{t('about.howSources')}</li>
            <li>{t('about.howHonesty')}</li>
            <li>{t('about.howAffiliate')}</li>
            <li>{t('about.whatShare')}</li>
          </ul>
          <h3 className="mt-6 text-lg font-semibold">{t('about.privacyTitle')}</h3>
          <p className="mt-2 text-sm text-gray-700 dark:text-gray-300">{t('about.privacyBody')}</p>
        </section>

        <section className="py-10">
          <h2 className="text-2xl font-bold">{t('about.whoTitle')}</h2>
          <p className="mt-2 text-sm text-gray-700 dark:text-gray-300">{t('about.whoBody', { email: SUPPORT_EMAIL })}</p>
          <p className="mt-3 text-base font-semibold">{t('about.slogan')}</p>
          <ul className="mt-5 flex flex-wrap gap-x-4 gap-y-2 text-sm">
            <li><Link href="/how-to-use" className="underline">{t('about.linkHowTo')}</Link></li>
            <li><Link href="/scam-shield" className="underline">{t('about.linkScam')}</Link></li>
            <li><Link href="/extension" className="underline">{t('about.linkExtension')}</Link></li>
            <li><Link href="/startup" className="underline">{t('about.linkStartup')}</Link></li>
            <li><Link href="/privacy" className="underline">{t('about.linkPrivacy')}</Link></li>
            <li><Link href="/terms" className="underline">{t('about.linkTerms')}</Link></li>
          </ul>
          <div className="mt-6 flex flex-wrap gap-3">
            <Link href="/chat" className="inline-block rounded-2xl bg-interactive px-6 py-3 font-semibold text-white">
              {t('about.ctaStart')}
            </Link>
          </div>
        </section>
      </article>
      <PublicFooter />
    </>
  )
}
