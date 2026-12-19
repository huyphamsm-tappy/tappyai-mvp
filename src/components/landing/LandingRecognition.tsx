'use client'

import type { LucideIcon } from 'lucide-react'
import { Cloud, Handshake, Sparkles } from 'lucide-react'
import LandingSection from './LandingSection'
import LandingIconCard from './LandingIconCard'

// Only relationships the owner has confirmed (brief 2026-12-10): Google for Startups Cloud
// Program support, Anthropic technology, and the Agoda / Vexere / Lazada platform relationships.
// No logos (trademarks), no volumes, no commercial terms, no traction claims.
const ITEMS: Array<{ icon: LucideIcon; key: string }> = [
  { icon: Cloud, key: 'google' },
  { icon: Sparkles, key: 'anthropic' },
  { icon: Handshake, key: 'platforms' },
]

export default function LandingRecognition() {
  return (
    <LandingSection id="partners" titleKey="landing.recog.title" introKey="landing.recog.intro">
      <ul className="mt-10 grid gap-5 md:grid-cols-3">
        {ITEMS.map(({ icon, key }) => (
          <LandingIconCard
            key={key}
            layout="stack"
            icon={icon}
            titleKey={`landing.recog.${key}.title`}
            descKey={`landing.recog.${key}.desc`}
          />
        ))}
      </ul>
    </LandingSection>
  )
}
