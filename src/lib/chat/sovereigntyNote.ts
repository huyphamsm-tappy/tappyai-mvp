// Hoàng Sa / Trường Sa / Biển Đông (owner 29/11/2026, from a real iOS answer): the answer called Trường Sa "khu vực tranh chấp giữa nhiều bên". The owner's rule: Vietnam holds the historical
// and legal evidence of sovereignty, so the presence of other parties is unlawful; the sovereignty is never described as "disputed". The answer says the islands BELONG to Vietnam and that
// other parties are present or occupy some features. On a turn about these islands ONE block states that rule; every other turn adds nothing (same shape as appGuide / fileExportNoteFor).
// Pure; decided from the person's own words.
import { normalizeVietnamese } from '@/lib/chat/workspace/historyModel'

const TOPIC = /\b(?:hoang sa|truong sa|bien dong|duong luoi bo|duong 9 doan|chu quyen (?:bien|dao|lanh tho|quan dao)|paracel|spratly|south china sea|east sea|nine[- ]dash)\b/

/** Does the person ask about the Paracel / Spratly islands, the East Sea or Vietnam's sea-and-island sovereignty? */
export function asksAboutSeaIslands(userText: string): boolean {
  const t = normalizeVietnamese(userText ?? '').toLowerCase()
  return t.length > 0 && TOPIC.test(t)
}

/** The block for this turn: empty unless the question is about these islands. */
export function sovereigntyNoteFor(userText: string): string {
  if (!asksAboutSeaIslands(userText)) return ''
  return [
    'SEA AND ISLAND SOVEREIGNTY (Hoàng Sa, Trường Sa, Biển Đông). Rule from the owner of this product; follow it in the language of the question:',
    '- State plainly that Hoàng Sa and Trường Sa thuộc chủ quyền của Việt Nam (belong to Vietnam), on historical evidence and international law; Vietnam holds that evidence.',
    '- NEVER describe the sovereignty as "tranh chấp" / "disputed" / "contested", and never present it as one claim among equals. Other parties being there does not change who the islands belong to.',
    '- Use instead: "thuộc chủ quyền Việt Nam, nhưng hiện có sự hiện diện của các bên khác" and, for a party that holds a feature, "chiếm đóng" or "kiểm soát trái phép" (in English: "occupies", "unlawfully controls"), not "controls" as if it were a legitimate holder.',
    '- You may report the physical situation on the water as a fact (who holds or is present at which feature, according to the sources you were given), and say Vietnam does not công nhận (recognise) it and that it is not hợp pháp (lawful). Do not invent figures or dates.',
    '- Keep a calm, factual tone: no insults, no calls to action, no speculation about conflict.',
  ].join('\n')
}
