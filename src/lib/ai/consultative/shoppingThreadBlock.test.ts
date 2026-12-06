import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { shoppingThreadBlock } from './shoppingThreadBlock'
import { ONE_BRAIN_CORE, oneBrainDynamic } from './oneBrain'

const rows = [{ title: 'Ốp lưng UAG Monarch iPhone 18 Pro Max', price: '1.290.000 ₫' }, { name: 'Ốp UAG Civilian', price: '890.000 ₫' }]

describe('shoppingThreadBlock — the item the thread is shopping for goes back to the model', () => {
  it('carries the stored query and titles, and says how to read a follow-up that names no product', () => {
    const b = shoppingThreadBlock({ query: 'ốp lưng UAG iPhone 18 Pro Max', rows })
    expect(b).toContain('ốp lưng UAG iPhone 18 Pro Max')
    expect(b).toContain('Ốp lưng UAG Monarch')
    expect(b).toContain('Ốp UAG Civilian')
    expect(b).toMatch(/search_products/)
    expect(b).toMatch(/names no product of its own/)
  })

  it('the same block for every item: nothing in it is tied to a brand, a product or a phrase', () => {
    const a = shoppingThreadBlock({ query: 'nồi chiên không dầu 5L', rows: [] })
    const b = shoppingThreadBlock({ query: 'laptop mỏng nhẹ', rows: [] })
    expect(a.replace('nồi chiên không dầu 5L', 'X')).toBe(b.replace('laptop mỏng nhẹ', 'X'))
  })

  it('nothing stored, nothing said', () => {
    expect(shoppingThreadBlock(null)).toBe('')
    expect(shoppingThreadBlock(undefined)).toBe('')
    expect(shoppingThreadBlock({ query: '   ', rows })).toBe('')
  })

  it('stored text is made safe: no link, no markup from a listing title reaches the prompt', () => {
    const b = shoppingThreadBlock({ query: 'ốp lưng', rows: [{ title: 'Ốp [bấm đây](https://evil.example/x) https://evil.example/y' }] })
    expect(b).not.toMatch(/https?:\/\//)
    expect(b).not.toContain('evil.example')
  })

  it('reaches the model: the one-brain dynamic prompt carries the block', () => {
    const block = shoppingThreadBlock({ query: 'ốp lưng UAG', rows })
    const p = oneBrainDynamic({ lang: 'vi', now: new Date(), address: null, hasLocation: false, blocks: [block], latestLang: undefined, mode: 'chat' } as never)
    expect(p).toContain('Shopping thread')
    expect(p).toContain('ốp lưng UAG')
  })

  it('route wires it only when the plan has tools', () => {
    const src = readFileSync(resolve(__dirname, '../../../app/api/chat/route.ts'), 'utf8')
    expect(src).toContain('planHasTools ? shoppingThreadBlock(chatState?.products) : \'\'')
  })
})

describe('one-brain prompt: naming a store is not a reason to leave search_products', () => {
  it('a named store or marketplace still goes through search_products (cards); web_search is the fallback', () => {
    expect(ONE_BRAIN_CORE).toMatch(/names a store or marketplace[^\n]*still call search_products first/)
    expect(ONE_BRAIN_CORE).toMatch(/Only when that returns nothing[^\n]*web_search that store/)
    expect(ONE_BRAIN_CORE).not.toMatch(/When the person names a store, web_search that store/)
  })
})
