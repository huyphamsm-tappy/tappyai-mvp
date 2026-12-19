import type { KnowledgeDataset, OfficialGroup, ScamScenario } from './types'
import { SCENARIOS_EN, GROUPS_EN, OFFICIAL_EN } from './bocongan2026.en'

// What an English reader sees of a scenario (owner 14/12/2026). The Vietnamese record stays the authoritative one; this only chooses which words to show.
// In English the TappyAI translation is the main text and `original` carries the published Vietnamese beside it, so the source is never hidden or rewritten.
// A scenario with no translation (a dataset added later) falls back to the Vietnamese it has, so nothing disappears.

export type Lang = 'vi' | 'en'

export interface ScenarioView {
  title: string
  summary: string
  guidance: ScamScenario['guidance']
  /** The published Vietnamese title/summary, when the main text is a translation. */
  original: { title: string; summary: string } | null
  translated: boolean
}

export function scenarioView(s: ScamScenario, lang: Lang): ScenarioView {
  const en = lang === 'en' ? SCENARIOS_EN[s.officialNumber] : undefined
  if (!en) return { title: s.official.title, summary: s.official.summary, guidance: s.guidance, original: null, translated: false }
  return {
    title: en.title,
    summary: en.summary,
    guidance: { warningSigns: en.warningSigns, commonRequests: en.commonRequests, whatToDo: en.whatToDo, whatNotToDo: en.whatNotToDo },
    original: { title: s.official.title, summary: s.official.summary },
    translated: true,
  }
}

export interface GroupView { label: string; description: string; original: { label: string; description: string } | null }

export function groupView(g: OfficialGroup, lang: Lang): GroupView {
  const en = lang === 'en' ? GROUPS_EN[g.officialNumber] : undefined
  if (!en) return { label: g.label, description: g.description, original: null }
  return { label: en.label, description: en.description, original: { label: g.label, description: g.description } }
}

export function officialView(d: KnowledgeDataset, lang: Lang): Pick<KnowledgeDataset['official'], 'attackerGoals' | 'preventionMeasures' | 'reportAdvice'> {
  if (lang !== 'en') return d.official
  return OFFICIAL_EN
}
