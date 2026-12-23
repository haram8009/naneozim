import { describe, expect, it } from 'vitest'
import {
  barPercent,
  floorPercent,
  formatItemWeight,
  formatKg,
  formatKgOf,
  formatTripDates,
  formatTripPeriod,
  formatG,
  gInput,
  gramsFromInput,
  gramsFromKgInput,
  kgInput,
} from '../format'

describe('g 무게 칸', () => {
  it('그램을 칸의 글자로 바꾸고 모르면 빈칸이다', () => {
    expect(gInput(200)).toBe('200')
    expect(gInput(0)).toBe('0')
    expect(gInput(null)).toBe('')
  })

  it('0 이상 정수만 그램으로 읽고 빈칸은 null이다', () => {
    expect(gramsFromInput(' 1250 ')).toBe(1250)
    expect(gramsFromInput('0')).toBe(0)
    expect(gramsFromInput('  ')).toBeNull()
    for (const text of ['0.2', '-1', '1e3', '0x10', '1,200', 'abc'])
      expect(gramsFromInput(text)).toBeNaN()
  })

  it('합계는 천 단위로 끊는다', () => {
    expect(formatG(215)).toBe('215 g')
    expect(formatG(1200)).toBe('1,200 g')
  })
})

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

describe('formatTripPeriod', () => {
  it('두 날짜의 달을 모두 쓰고 몇 박 며칠을 붙인다', () => {
    expect(formatTripPeriod('2026-12-03', '2026-12-06')).toBe('12월 3일 – 12월 6일 · 3박 4일')
  })

  it('해가 바뀌어도 박 수를 센다', () => {
    expect(formatTripPeriod('2026-12-30', '2027-01-02')).toBe('12월 30일 – 1월 2일 · 3박 4일')
  })

  it('당일치기는 하루만 쓴다', () => {
    expect(formatTripPeriod('2026-12-20', '2026-12-20')).toBe('12월 20일 · 당일치기')
  })
})

describe('formatKgOf', () => {
  it('합계와 허용량을 한 줄로 쓴다', () => {
    expect(formatKgOf(600, 7000)).toBe('0.6 / 7 kg')
    expect(formatKgOf(16200, 15000)).toBe('16.2 / 15 kg')
  })
})

describe('floorPercent', () => {
  it('NT35 32개 중 12개면 37%, 짐이 없으면 0%', () => {
    expect(floorPercent(12, 32)).toBe(37)
    expect(floorPercent(0, 0)).toBe(0)
  })

  it('소수점을 버린다', () => {
    expect(floorPercent(5, 9)).toBe(55)
    expect(floorPercent(9, 9)).toBe(100)
  })

  it('전체가 0이면 0이다', () => {
    expect(floorPercent(0, 0)).toBe(0)
  })
})

describe('barPercent', () => {
  it('허용량에 대한 비율이고 100을 넘지 않는다', () => {
    expect(barPercent(600, 7000)).toBeCloseTo(8.57, 1)
    expect(barPercent(16200, 15000)).toBe(100)
  })

  it('허용량이 0kg이면 짐이 있을 때 가득, 없을 때 비어 있다', () => {
    expect(barPercent(100, 0)).toBe(100)
    expect(barPercent(0, 0)).toBe(0)
  })
})
