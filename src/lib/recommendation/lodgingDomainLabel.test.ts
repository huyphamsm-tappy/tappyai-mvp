// 3/12/2026: a lodging search with no stated domain (search_places type=hotel is 'place') was labelled domain=food. The label follows the rows' own categories.
import { describe, it, expect } from 'vitest'
import { placeRecommendations } from './fromToolResult'

const result = (rows: Record<string, unknown>[], domain: string = 'place') => ({ _tappy_place_domain: domain, results: rows })
const hotel = (name: string, types: string[]) => ({ name, place_types: types, address: 'Quy Nhơn' })

const domainOf = (rows: Record<string, unknown>[], stated?: string) =>
  placeRecommendations(result(rows, stated), 'Quy Nhơn')[0]?.entity.domain

describe('entity domain label follows the rows when the stated domain is unknown', () => {
  it('Google Maps lodging labels (Vietnamese and English) -> travel', () => {
    expect(domainOf([hotel('A', ['Khách sạn']), hotel('B', ['Resort']), hotel('C', ['Hotel'])])).toBe('travel')
    expect(domainOf([hotel('A', ['Nhà nghỉ']), hotel('B', ['Homestay'])])).toBe('travel')
  })
  it('OSM tourism tag -> travel', () => {
    expect(domainOf([{ name: 'A', tourism: 'hotel' }, { name: 'B', tourism: 'guest_house' }])).toBe('travel')
  })
  it('a set that is not mostly lodging keeps the shipped default', () => {
    expect(domainOf([hotel('A', ['Nhà hàng']), hotel('B', ['Quán cà phê']), hotel('C', ['Khách sạn'])])).toBe('food')
    expect(domainOf([hotel('A', ['Bảo tàng'])])).toBe('food')
  })
  it('a stated domain is never overridden by the label rule', () => {
    expect(domainOf([hotel('A', ['Khách sạn'])], 'food')).toBe('food')
  })
  it('a word inside another word does not count', () => {
    expect(domainOf([hotel('A', ['Hotelier school'.replace('Hotelier', 'Hoteliers')])])).toBe('food')
  })
})
