import { describe, expect, it } from 'vitest'

import { localizeNotificationText } from './localize'

describe('notification text follows the language of the request', () => {
  const lunch = { title: 'TappyAI 🍜', body: 'Tới giờ ăn trưa rồi! Để Tappy gợi ý nhà hàng ngon gần bạn nhé?' }

  it('leaves Vietnamese exactly as stored', () => {
    expect(localizeNotificationText(lunch, 'vi')).toEqual(lunch)
  })

  it('shows English for the fixed texts the crons store, keeping the emoji', () => {
    expect(localizeNotificationText(lunch, 'en').body).toBe('Lunchtime! Want Tappy to suggest a great restaurant near you?')
    expect(localizeNotificationText({ title: '🛍️ Deal hôm nay cho bạn!', body: 'x' }, 'en').title).toBe('🛍️ Today’s deals for you!')
    expect(localizeNotificationText({ title: '🎉 Thứ 6 rồi!', body: 'x' }, 'en').title).toBe('🎉 It’s Friday!')
    expect(localizeNotificationText({ title: 'Nhắc lịch đặt chỗ 📅', body: 'Bạn có lịch tại Quán A vào 20:00 thứ Hai. Chúc bạn có trải nghiệm tuyệt vời!' }, 'en'))
      .toEqual({ title: 'Booking reminder 📅', body: 'You have a booking at Quán A on 20:00 thứ Hai. Enjoy your experience!' })
  })

  it('prefers an English text a producer stored in data.i18n.en', () => {
    const n = { title: 'Xin chào', body: 'Nội dung', data: { i18n: { en: { title: 'Hello', body: 'Content' } } } }
    expect(localizeNotificationText(n, 'en')).toEqual({ title: 'Hello', body: 'Content' })
    expect(localizeNotificationText(n, 'vi')).toEqual({ title: 'Xin chào', body: 'Nội dung' })
  })

  it('returns text it has no English for as stored, never blank', () => {
    const ai = { title: 'Thứ 2 ở Sài Gòn, khởi động nhẹ nhàng!', body: 'Làm ly cà phê sữa đá' }
    expect(localizeNotificationText(ai, 'en')).toEqual(ai)
  })
})
