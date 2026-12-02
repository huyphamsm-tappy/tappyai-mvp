import { describe, expect, it } from 'vitest'
import { stripZeroLimits } from './zeroLimits'

describe('stripZeroLimits: a cap or a minimum of 0 is "no cap" / "no minimum", never printed as a number', () => {
  it('drops both zero clauses of the GOSUMO offer', () => {
    expect(stripZeroLimits('Giảm 12%-tối đa 0 VNĐ cho đơn tối thiểu 0 VNĐ')).toBe('Giảm 12%')
  })

  it('drops the zero cap inside a longer sentence and keeps the rest', () => {
    expect(stripZeroLimits('[GOSUMO] [GOSUMO]-Giảm 12%-tối đa 0 VNĐ cho đơn tối thiểu 0 VNĐ')).toBe('[GOSUMO] [GOSUMO]-Giảm 12%')
  })

  it('drops only the zero clause when the other one is real', () => {
    expect(stripZeroLimits('Giảm 10% tối đa 0 VNĐ cho đơn tối thiểu 100,000 VNĐ')).toBe('Giảm 10% cho đơn tối thiểu 100,000 VNĐ')
    expect(stripZeroLimits('Giảm 13%-tối đa 4,000,000 VNĐ cho đơn tối thiểu 0 VND')).toBe('Giảm 13%-tối đa 4,000,000 VNĐ')
  })

  it('never touches real amounts, including ones that merely contain a zero', () => {
    const real = 'Giảm 50,000 VNĐ cho đơn tối thiểu 100,000 VNĐ'
    expect(stripZeroLimits(real)).toBe(real)
    expect(stripZeroLimits('Giảm 13%-tối đa 4,000,000 VNĐ cho đơn tối thiểu 100,000 VNĐ')).toBe('Giảm 13%-tối đa 4,000,000 VNĐ cho đơn tối thiểu 100,000 VNĐ')
    expect(stripZeroLimits('tối đa 0,5 triệu')).toBe('tối đa 0,5 triệu')
    expect(stripZeroLimits('đơn tối thiểu 05 sản phẩm')).toBe('đơn tối thiểu 05 sản phẩm')
  })

  it('leaves text without a limit, and null, alone', () => {
    expect(stripZeroLimits('Sàn mua sắm online')).toBe('Sàn mua sắm online')
    expect(stripZeroLimits(null)).toBeNull()
  })

  it('does not return an empty label: if nothing is left it returns the original', () => {
    expect(stripZeroLimits('tối đa 0 VNĐ')).toBe('tối đa 0 VNĐ')
  })
})
