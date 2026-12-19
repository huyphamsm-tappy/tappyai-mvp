'use client'

import type { LucideIcon } from 'lucide-react'
import { BrainCircuit, ChevronRight, Compass, MessagesSquare, ShieldCheck, Sparkles } from 'lucide-react'
import { useTranslation } from '@/lib/i18n/useTranslation'
import LandingSection from './LandingSection'
import LandingIconCard from './LandingIconCard'

// The five product pillars (owner brief 2026-12-10). One product, five parts —
// the journey strip above them states the shared flow so they read as one experience.
const PILLARS: Array<{ icon: LucideIcon; key: string }> = [
  { icon: BrainCircuit, key: 'intelligence' },
  { icon: Compass, key: 'discovery' },
  { icon: ShieldCheck, key: 'tools' },
  { icon: MessagesSquare, key: 'social' },
  { icon: Sparkles, key: 'experience' },
]

const JOURNEY = ['discover', 'understand', 'compare', 'decide', 'act'] as const

export default function LandingOverview() {
  const { t } = useTranslation()

  return (
    <LandingSection id="product" titleKey="landing.product.title" introKey="landing.product.intro">
      <ol
        aria-label={t('landing.journey.label')}
        className="mt-8 flex flex-wrap items-center gap-x-1 gap-y-2 text-sm font-semibold sm:text-base"
      >
        {JOURNEY.map((step, i) => (
          <li key={step} className="flex items-center gap-1">
            <span className="rounded-full border border-white/15 bg-white/5 px-4 py-1.5">
              {t(`landing.journey.${step}`)}
            </span>
            {i < JOURNEY.length - 1 && (
              <ChevronRight size={16} aria-hidden="true" className="text-accent-400" />
            )}
          </li>
        ))}
      </ol>

      <div className="mt-8 grid gap-5 md:grid-cols-2 lg:grid-cols-3">
        {PILLARS.map(({ icon, key }) => (
          <LandingIconCard
            key={key}
            as="article"
            layout="stack"
            icon={icon}
            accent={key === 'experience' ? 'accent' : 'primary'}
            titleKey={`landing.pillar.${key}.title`}
            descKey={`landing.pillar.${key}.desc`}
          />
        ))}
      </div>
    </LandingSection>
  )
}
