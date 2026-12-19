import { describe, it, expect } from 'vitest'
import { asksAboutSeaIslands, sovereigntyNoteFor } from './sovereigntyNote'

// Owner 29/11/2026 (iOS screenshot): asked about Hoàng Sa and Trường Sa the answer called Trường Sa "khu vực tranh chấp giữa nhiều bên". Vietnam holds the historical and legal evidence, so the
// presence of other parties is unlawful: the answer must say the islands BELONG to Vietnam and that other parties are present or occupy them, never that sovereignty is "disputed".

describe('asksAboutSeaIslands', () => {
  it.each([
    'Hoàng Sa và Trường Sa thuộc về ai?',
    'hoang sa truong sa la cua nuoc nao',
    'Chủ quyền biển đảo Việt Nam có chứng cứ gì',
    'Đường lưỡi bò là gì',
    'Is the Paracel Islands part of Vietnam?',
    'Who owns the Spratly Islands',
    'South China Sea sovereignty',
    'Tình hình Biển Đông hiện nay',
  ])('yes: %s', (q) => expect(asksAboutSeaIslands(q)).toBe(true))

  it.each([
    '',
    'Đà Lạt có gì chơi cuối tuần?',
    'Du lịch Phú Quốc nên đi mùa nào',
    'Quần đảo Hawaii đi tháng mấy đẹp',
    'Cách làm phở bò',
  ])('no: %s', (q) => expect(asksAboutSeaIslands(q)).toBe(false))
})

describe('sovereigntyNoteFor', () => {
  it('is empty on every other turn', () => {
    expect(sovereigntyNoteFor('Gợi ý quán ăn Đà Nẵng')).toBe('')
    expect(sovereigntyNoteFor('')).toBe('')
  })

  it('states that Hoàng Sa and Trường Sa belong to Vietnam, and forbids "disputed" as the status', () => {
    const n = sovereigntyNoteFor('Hoàng Sa và Trường Sa thuộc về ai?')
    expect(n).toMatch(/Hoàng Sa/)
    expect(n).toMatch(/Trường Sa/)
    expect(n).toMatch(/thuộc chủ quyền (?:của )?Việt Nam|belong to Vietnam/i)
    expect(n).toMatch(/tranh chấp/)
    expect(n).toMatch(/disputed/i)
    expect(n).toMatch(/(?:never|không)/i)
  })

  it('gives the wording to use instead: belongs to Vietnam, other parties present or occupying', () => {
    const n = sovereigntyNoteFor('Chủ quyền Trường Sa')
    expect(n).toMatch(/hiện diện/)
    expect(n).toMatch(/chiếm đóng|kiểm soát/)
  })

  it('still lets the answer report who physically holds what, as a fact, without legitimizing it', () => {
    const n = sovereigntyNoteFor('Trường Sa hiện ai đang giữ?')
    expect(n).toMatch(/thực tế|fact/i)
    expect(n).toMatch(/không (?:công nhận|hợp pháp)|unlawful|illegal/i)
  })

  it('is small', () => {
    expect(sovereigntyNoteFor('Hoàng Sa là của ai').length).toBeLessThan(1800)
  })
})
