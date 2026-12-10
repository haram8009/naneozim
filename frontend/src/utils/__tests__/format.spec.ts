import { describe, expect, it } from 'vitest'
import { formatItemWeight, formatKg, formatTripDates, gramsFromKgInput, kgInput } from '../format'

describe('kgInput', () => {
  it('그램을 무게 칸에 넣을 kg 글자로 바꾼다', () => {
    expect(kgInput(200)).toBe('0.2')
    expect(kgInput(2000)).toBe('2')
    expect(kgInput(1250)).toBe('1.25')
  })

  it('무게를 모르면 빈칸이다', () => {
    expect(kgInput(null)).toBe('')
  })
})

describe('gramsFromKgInput', () => {
  it('kg 글자를 그램 정수로 바꾼다', () => {
    expect(gramsFromKgInput('0.2')).toBe(200)
    expect(gramsFromKgInput(' 1.25 ')).toBe(1250)
    expect(gramsFromKgInput('0')).toBe(0)
    expect(gramsFromKgInput('0.0005')).toBe(1)
  })

  it('빈칸은 null이다', () => {
    expect(gramsFromKgInput('')).toBeNull()
    expect(gramsFromKgInput('  ')).toBeNull()
  })

  it('숫자가 아니거나 0보다 작으면 NaN이다', () => {
    expect(gramsFromKgInput('abc')).toBeNaN()
    expect(gramsFromKgInput('-1')).toBeNaN()
  })
})

describe('formatKg', () => {
  it('그램을 소수 한 자리 kg로 바꾼다', () => {
    expect(formatKg(400)).toBe('0.4 kg')
    expect(formatKg(1400)).toBe('1.4 kg')
    expect(formatKg(1250)).toBe('1.3 kg')
  })

  it('딱 떨어지면 소수점을 쓰지 않는다', () => {
    expect(formatKg(1000)).toBe('1 kg')
    expect(formatKg(0)).toBe('0 kg')
  })
})

describe('formatItemWeight', () => {
  it('어림값이면 앞에 예상을 붙인다', () => {
    expect(formatItemWeight({ weightG: 1400, weightEstimated: true })).toBe('예상 1.4 kg')
    expect(formatItemWeight({ weightG: 1400, weightEstimated: false })).toBe('1.4 kg')
  })

  it('무게를 모르면 null이다', () => {
    expect(formatItemWeight({ weightG: null, weightEstimated: true })).toBeNull()
  })
})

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
