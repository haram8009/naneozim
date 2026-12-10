import { describe, expect, it } from 'vitest'
import { formatTripDates } from '../format'

describe('formatTripDates', () => {
  it('같은 달이면 끝 날짜에 달을 쓰지 않는다', () => {
    expect(formatTripDates('2026-12-03', '2026-12-06')).toBe('12월 3일 – 6일')
  })

  it('달이 바뀌면 끝 날짜에도 달을 쓴다', () => {
    expect(formatTripDates('2026-12-30', '2027-01-02')).toBe('12월 30일 – 1월 2일')
  })

  it('당일치기는 하루만 쓴다', () => {
    expect(formatTripDates('2026-12-20', '2026-12-20')).toBe('12월 20일')
  })
})
