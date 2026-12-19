// A notification is stored once, in the language it was written in (Vietnamese). The Inbox shows it in the language of the REQUEST
// (?lang= / Accept-Language, see requestLocale), so a user who switched the app to English is not handed Vietnamese text.
//
// Two sources of English, in order:
//   1. `data.i18n.en = { title?, body? }` written by a producer that has both languages (use this for any new producer);
//   2. the fixed texts the crons have always stored, matched exactly (ignoring a leading emoji) in EN_BY_VI below.
// Text written by a model for one person (a morning brief, a weekly recap) has no English twin and is returned as stored.
// This is a projection at read time: nothing in the table changes, and a push is still sent in the language it was written in.

import type { RequestLocale } from '@/lib/i18n/requestLocale'

// Leading emoji / symbols / spaces are not part of the wording, so '🛍️ Deal hôm nay cho bạn!' and 'Deal hôm nay cho bạn!' are one entry.
const LEADING = /^[^\p{L}\p{N}]+/u
const split = (s: string): { lead: string; rest: string } => {
  const m = s.match(LEADING)
  return m ? { lead: m[0], rest: s.slice(m[0].length) } : { lead: '', rest: s }
}

const EN_BY_VI: Readonly<Record<string, string>> = {
  // lunch reminder
  'Tới giờ ăn trưa rồi! Để Tappy gợi ý nhà hàng ngon gần bạn nhé?': 'Lunchtime! Want Tappy to suggest a great restaurant near you?',
  // morning brief (plain version) and weekly recap / deal alert (plain versions)
  'Mở Tappy để tìm điểm ăn uống hoặc vui chơi hôm nay nhé!': 'Open Tappy to find somewhere to eat or have fun today!',
  'Thứ 6 rồi!': 'It’s Friday!',
  'Cuối tuần vui!': 'Happy weekend!',
  'Chào buổi sáng!': 'Good morning!',
  'Tuần của bạn cùng Tappy!': 'Your week with Tappy!',
  'Tappy đã đồng hành cùng bạn cả tuần. Tuần tới khám phá gì tiếp nhé?': 'Tappy was with you all week. What shall we explore next week?',
  'Deal hôm nay cho bạn!': 'Today’s deals for you!',
  // shopping digests
  'Deal mua sắm hôm nay': 'Today’s shopping deals',
  'Ưu đãi mua sắm hôm nay': 'Today’s shopping offers',
  'Khám phá Shopee, ShopeeFood và TikTok Shop — mua sắm, đặt món tiện lợi mỗi ngày!': 'Explore Shopee, ShopeeFood and TikTok Shop — shop and order food with ease every day!',
  'Khám phá Shopee và TikTok Shop để tìm món đồ yêu thích với nhiều lựa chọn mua sắm hấp dẫn.': 'Explore Shopee and TikTok Shop to find things you love, with plenty of great shopping choices.',
  // booking reminder
  'Nhắc lịch đặt chỗ 📅': 'Booking reminder 📅',
}

const BOOKING_BODY = /^Bạn có lịch tại (.+) vào (.+)\. Chúc bạn có trải nghiệm tuyệt vời!$/

function englishOf(text: string): string | null {
  const { lead, rest } = split(text)
  const hit = EN_BY_VI[rest] ?? EN_BY_VI[text]
  if (hit) return EN_BY_VI[text] ? hit : lead + hit
  const m = rest.match(BOOKING_BODY)
  if (m) return `You have a booking at ${m[1]} on ${m[2]}. Enjoy your experience!`
  return null
}

function fromData(data: unknown, field: 'title' | 'body'): string | null {
  const en = (data as { i18n?: { en?: Record<string, unknown> } } | null | undefined)?.i18n?.en
  const v = en?.[field]
  return typeof v === 'string' && v.trim() ? v : null
}

/** The title and body to show for [locale]. Vietnamese is what is stored, so it is returned untouched. */
export function localizeNotificationText(
  n: { title: string; body: string; data?: unknown },
  locale: RequestLocale,
): { title: string; body: string } {
  if (locale !== 'en') return { title: n.title, body: n.body }
  return {
    title: fromData(n.data, 'title') ?? englishOf(n.title) ?? n.title,
    body: fromData(n.data, 'body') ?? englishOf(n.body) ?? n.body,
  }
}
