// Accesstrade writes "no cap" and "no minimum" as the number 0: "Giảm 12%-tối đa 0 VNĐ cho đơn tối thiểu 0 VNĐ" (owner saw it on the Deals page 2/12/2026).
// A person reads "tối đa 0 VNĐ" as "the discount is at most zero", the opposite of what it means. The clause says nothing real, so it is dropped; a real amount is never touched.
// Pure. Applied where the deal is read (lib/deals/partnerDeals.ts), so every client gets the same text.

const UNIT = String.raw`(?:VNĐ|VND|₫|đ)(?!\p{L})`
// 0 (or 0.000 / 0,00) that is the WHOLE number: "0,5" and "05" are real amounts and stay.
const ZERO = String.raw`0(?:[.,]0+)*(?![\d.,]*[1-9])\s*`
const CAP = new RegExp(String.raw`[\s,;-]*tối đa\s+${ZERO}${UNIT}`, 'giu')
const MINIMUM = new RegExp(String.raw`[\s,;-]*(?:cho\s+)?đơn\s+tối thiểu\s+${ZERO}${UNIT}`, 'giu')

export function stripZeroLimits(text: string | null): string | null {
  if (text === null) return null
  const original = text.normalize('NFC')
  const cleaned = original.replace(CAP, '').replace(MINIMUM, '').replace(/[\s,;-]+$/u, '').trim()
  return cleaned ? cleaned : text
}
