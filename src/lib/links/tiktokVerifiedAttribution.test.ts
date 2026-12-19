import { describe, it, expect } from 'vitest'
import { attributeTikTok } from './tiktokAttribution'
import { areaPhrasesOf, isGenericName } from './placeAttribution'

// Verified attribution: the review button is sent only when the clip's own text names the venue
// AND the area of that venue's own address. Venues and areas below are deliberately varied.

const ADDR = new Map<string, string>([
  ['Quán Nhà', '12 Võ Văn Kiệt, Phường 1, Quận 6, Thành phố Hồ Chí Minh, Việt Nam'],
  ['Bún bò Huế O Xuân', '45 Lê Lợi, Phường Phú Hội, Thành phố Huế, Thừa Thiên Huế, Việt Nam'],
  ['Cà phê Muối Chú Long', '8 Hàng Bài, Hoàn Kiếm, Hà Nội'],
  ['Mì Quảng Bà Mua', '19 Trần Bình Trọng, Hải Châu, Đà Nẵng'],
  ['Cơm tấm Ba Ghiền', '84 Đặng Văn Ngữ, Phường 14, Quận Phú Nhuận, TP.HCM'],
])
const NAMES = [...ADDR.keys()]
const url = (n: number) => `https://www.tiktok.com/@u${n}/video/${String(n).repeat(19).slice(0, 19)}`

describe('verified attribution (name + area)', () => {
  it('a venue named only with everyday words is never verified, even if the clip says the word', () => {
    const r = [{ title: 'Về nhà ăn cơm Võ Văn Kiệt quận 6 ngon quá', link: url(1), snippet: '' }]
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.size).toBe(0)
    expect(isGenericName('Quán Nhà')).toBe(true)
  })

  it('a strong name written whole but with NO place named in the clip is NOT verified (could be another branch)', () => {
    const r = [{ title: 'Review Bún bò Huế O Xuân ngon nhất', link: url(2), snippet: '' }]
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.size).toBe(0)
  })

  it('a strong name written whole, with the venue\'s own city named, is verified', () => {
    const r = [{ title: 'Review Bún bò Huế O Xuân ngon nhất ở Huế', link: url(2), snippet: '' }]
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.get('Bún bò Huế O Xuân')).toBe(url(2))
  })

  it('a strong name whose clip names a branch in another province is not verified', () => {
    const r = [{ title: 'Cà phê Muối Chú Long đã có mặt tại Vinh Nghệ An', link: url(11), snippet: '' }]
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.size).toBe(0)
  })

  it('a strong name whose clip places it in ANOTHER city is not verified', () => {
    const r = [{ title: 'Bún bò Huế O Xuân ở Sài Gòn Quận 3', link: url(9), snippet: '' }]
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.size).toBe(0)
  })

  it('a weak name (one real word, rest category words) still needs the area', () => {
    const r = [{ title: 'Cơm tấm Ba Ghiền ngon nhất', link: url(10), snippet: '' }]
    const weak = new Map<string, string>([['Cơm tấm Ba', '84 Đặng Văn Ngữ, Phường 14, Quận Phú Nhuận, TP.HCM']])
    expect(attributeTikTok([{ title: 'Cơm tấm Ba ngon nhất', link: url(10), snippet: '' }], ['Cơm tấm Ba'], weak).perPlace.size).toBe(0)
    expect(r.length).toBe(1)
  })

  it('area without the venue name is not verified', () => {
    const r = [{ title: 'Ăn gì ở Phú Hội Huế', link: url(3), snippet: '' }]
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.size).toBe(0)
  })

  it('name AND own area together are verified', () => {
    const r = [{ title: 'Bún bò Huế O Xuân - Lê Lợi Huế, nước dùng đậm đà', link: url(4), snippet: '' }]
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.get('Bún bò Huế O Xuân')).toBe(url(4))
  })

  it('a hashtag-glued district counts, and "Q.6" is read as "quận 6"', () => {
    const r = [{ title: 'Mì Quảng Bà Mua #haichau #danang', link: url(5), snippet: '' }]
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.get('Mì Quảng Bà Mua')).toBe(url(5))
    expect(areaPhrasesOf('1 Nguyễn Trãi, Q.6, TP.HCM').some(p => p.join(' ') === 'quan 6')).toBe(true)
  })

  it('same name in another area is not verified', () => {
    const r = [{ title: 'Cà phê Muối Chú Long chi nhánh Sài Gòn Quận 1', link: url(6), snippet: '' }]
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.size).toBe(0)
  })

  it('a venue with no usable address area and no strong name is never verified', () => {
    const r = [{ title: 'Cơm tấm Ba Ghiền Phú Nhuận', link: url(7), snippet: '' }]
    // weak name ("Cơm tấm Ba": no real word of 4+ letters) with an empty address: nothing to confirm it
    const noAddr = new Map<string, string>([['Cơm tấm Ba', '']])
    expect(attributeTikTok([{ title: 'Cơm tấm Ba Phú Nhuận', link: url(7), snippet: '' }], ['Cơm tấm Ba'], noAddr).perPlace.size).toBe(0)
    // the same clip for the venue whose address names Phú Nhuận is verified
    expect(attributeTikTok(r, NAMES, ADDR).perPlace.get('Cơm tấm Ba Ghiền')).toBe(url(7))
  })

  it('without addresses the older looser rule is unchanged', () => {
    const r = [{ title: 'Bún bò Huế O Xuân ngon nhất', link: url(8), snippet: '' }]
    expect(attributeTikTok(r, NAMES).perPlace.get('Bún bò Huế O Xuân')).toBe(url(8))
  })
})
