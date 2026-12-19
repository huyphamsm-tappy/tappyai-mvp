import { plainValue } from './serverCarried'
import type { ChatSessionState } from './chatSessionState'

/**
 * The item this conversation is shopping for, handed back to the model (owner 06/12/2026: "ốp lưng uag cho 18pm" → "kiếm link đặt hàng" → "lazada hay shopee ko có à").
 *
 * On the one-brain path no code decides a turn is shopping: the model reads each message alone and a short follow-up that names no product
 * ("kiếm link đặt hàng", "lazada hay shopee?") lost the item, because the server stored the last product search (chatSessionState.products) and
 * nothing read it back. This block is that one place: the stored query and the titles it found, from what the SERVER stored (never from the client's
 * copy of a reply — serverCarried.ts trust boundary), as context for the latest message. No product, brand or phrase is named here.
 */
export function shoppingThreadBlock(products: ChatSessionState['products'] | null | undefined): string {
  const query = plainValue(products?.query)
  if (!query) return ''
  const titles = (products?.rows ?? []).map(r => plainValue(r.title ?? r.name)).filter((t): t is string => !!t).slice(0, 4)
  return [
    `Shopping thread: earlier in this conversation the person was shopping for "${query.slice(0, 160)}"${titles.length ? ` (the listings found: ${titles.map(t => `"${t.slice(0, 80)}"`).join('; ')})` : ''}.`,
    'When the latest message is about buying, a link, a price, a store or a marketplace and names no product of its own, it is about THAT item: call search_products with that item as the query' +
      ' (purchase_links true when they ask for a link, where to buy or a store) instead of asking which product or answering without a search. A message about something else is not about it.',
  ].join(' ')
}
