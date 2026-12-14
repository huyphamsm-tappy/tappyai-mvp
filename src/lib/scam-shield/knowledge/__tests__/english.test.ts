import { describe, it, expect } from 'vitest'
import { BOCONGAN_2026 } from '../bocongan2026'
import { SCENARIOS_EN, GROUPS_EN, OFFICIAL_EN } from '../bocongan2026.en'
import { scenarioView, groupView, officialView } from '../localize'

// Owner 14/12/2026: an English reader of Scam Shield saw Vietnamese only. The English file must cover EVERY record, line for line, and contain no Vietnamese.
const VI = /[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]/i
const flat = (v: unknown): string[] => (Array.isArray(v) ? v.flatMap(flat) : typeof v === 'object' && v ? Object.values(v).flatMap(flat) : [String(v)])

describe('Scam Shield knowledge: English translation covers the whole dataset', () => {
  it('every scenario has an English record with the same list lengths as the Vietnamese one', () => {
    for (const s of BOCONGAN_2026.scenarios) {
      const en = SCENARIOS_EN[s.officialNumber]
      expect(en, `scenario ${s.officialNumber}`).toBeDefined()
      expect(en.warningSigns.length, `${s.officialNumber} warningSigns`).toBe(s.guidance.warningSigns.length)
      expect(en.commonRequests.length, `${s.officialNumber} commonRequests`).toBe(s.guidance.commonRequests.length)
      expect(en.whatToDo.length, `${s.officialNumber} whatToDo`).toBe(s.guidance.whatToDo.length)
      expect(en.whatNotToDo.length, `${s.officialNumber} whatNotToDo`).toBe(s.guidance.whatNotToDo.length)
    }
    expect(Object.keys(SCENARIOS_EN).length).toBe(BOCONGAN_2026.scenarios.length)
  })
  it('every group, goal and prevention measure is translated, and nothing translated contains Vietnamese letters', () => {
    for (const g of BOCONGAN_2026.groups) expect(GROUPS_EN[g.officialNumber], `group ${g.officialNumber}`).toBeDefined()
    expect(OFFICIAL_EN.attackerGoals.length).toBe(BOCONGAN_2026.official.attackerGoals.length)
    expect(OFFICIAL_EN.preventionMeasures.length).toBe(BOCONGAN_2026.official.preventionMeasures.length)
    const bad = flat([SCENARIOS_EN, GROUPS_EN, OFFICIAL_EN]).filter(s => VI.test(s))
    expect(bad).toEqual([])
  })
  it('the English view puts the translation first and keeps the published Vietnamese beside it', () => {
    const s = BOCONGAN_2026.scenarios.find(x => x.officialNumber === 3)!
    const en = scenarioView(s, 'en')
    expect(en.translated).toBe(true)
    expect(en.title).toBe('Impersonating law-enforcement and judicial bodies')
    expect(en.original?.title).toBe(s.official.title)
    expect(en.guidance.whatToDo[1]).toMatch(/113/)
    const vi = scenarioView(s, 'vi')
    expect(vi.translated).toBe(false)
    expect(vi.title).toBe(s.official.title)
    expect(vi.guidance).toBe(s.guidance)
    expect(groupView(BOCONGAN_2026.groups[0], 'en').original?.label).toBe(BOCONGAN_2026.groups[0].label)
    expect(officialView(BOCONGAN_2026, 'vi')).toBe(BOCONGAN_2026.official)
  })
})
