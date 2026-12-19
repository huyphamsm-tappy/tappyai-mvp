// The character art of a plan on the account card. The files in /public/subscription are named after the CHARACTER (momo, coco, tappy, milo, sunny), which is the plan's label, not its id:
// a Tappy plan is `promax1m` / `promax3m` and /subscription/promax1m.webp does not exist. Same mapping as lib/payments/subscriptionCatalog (CHARACTER.image). Pure, client-safe.
import { PLAN_CONFIG } from '@/lib/plans/planConfig'

const ART = ['momo', 'coco', 'tappy', 'milo', 'sunny'] as const

export function planArtSrc(planId: string): string {
  const label = (PLAN_CONFIG as Record<string, { label?: string } | undefined>)[planId]?.label?.toLowerCase()
  const file = (ART as readonly string[]).includes(label ?? '') ? label : 'tappy'
  return `/subscription/${file}.webp`
}
