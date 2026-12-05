import { describe, expect, it } from 'vitest'
import { readStayOffer } from './stayOffer'

const base = { platform: 'Agoda', amount: 231_481, currency: 'VND', unit: 'per_night', checkedAt: '2026-12-05T07:47:00.000Z' }

describe('stayOffer.url (the hotel\'s own Agoda page, for the card\'s booking button)', () => {
  it('passes an https booking URL through', () => {
    expect(readStayOffer({ ...base, url: 'https://www.agoda.com/partners/partnersearch.aspx?cid=1&hid=4942635' })?.url).toBe('https://www.agoda.com/partners/partnersearch.aspx?cid=1&hid=4942635')
  })
  it('drops a URL that is not https, not a URL, or too long; the price line stays', () => {
    for (const url of ['http://www.agoda.com/x', 'javascript:alert(1)', 'not a url', 'https://x.test/' + 'a'.repeat(2100), 42, '']) {
      const o = readStayOffer({ ...base, url })
      expect(o).not.toBeNull()
      expect(o).not.toHaveProperty('url')
    }
  })
  it('an offer without url stays valid and has no url', () => {
    expect(readStayOffer(base)).not.toHaveProperty('url')
  })
})
