import { describe, expect, it } from 'vitest'
import {
  addMonths,
  daysUntil,
  dayLabel,
  isHoliday,
  isRedDay,
  monthCells,
  monthOf,
  monthTitle,
  shortDate,
  todayInSeoul,
  weekdayName,
  seoulDateTime,
} from '../calendar'

describe('todayInSeoul', () => {
  it('서울 시각으로 날짜를 정한다 (UTC 15시는 서울 다음 날 0시)', () => {
    expect(todayInSeoul(new Date('2026-12-10T15:00:00Z'))).toBe('2026-12-11')
    expect(todayInSeoul(new Date('2026-12-10T14:59:59Z'))).toBe('2026-12-10')
  })
})

describe('monthCells', () => {
  it('1일 앞을 요일 수만큼 비우고 그달 날짜를 차례로 둔다', () => {
    // 2026년 12월 1일은 화요일
    const cells = monthCells('2026-12')
    expect(cells.slice(0, 3)).toEqual([null, null, '2026-12-01'])
    expect(cells[cells.length - 1]).toBe('2026-12-31')
    expect(cells).toHaveLength(2 + 31)
  })

  it('윤년 2월은 29일까지 둔다', () => {
    expect(monthCells('2028-02').slice(-1)[0]).toBe('2028-02-29')
  })
})

describe('addMonths', () => {
  it('해를 넘어 앞뒤 달로 간다', () => {
    expect(addMonths('2026-12', 1)).toBe('2027-01')
    expect(addMonths('2027-01', -1)).toBe('2026-12')
  })

  it('날짜에서 그 달을 꺼낸다', () => {
    expect(monthOf('2026-12-03')).toBe('2026-12')
  })
})

describe('isRedDay', () => {
  it('일요일은 빨간 날이다', () => {
    expect(isRedDay('2026-12-06')).toBe(true)
    expect(isRedDay('2026-12-07')).toBe(false)
  })

  it('공휴일과 대체공휴일은 빨간 날이다', () => {
    expect(isRedDay('2026-12-25')).toBe(true)
    expect(isRedDay('2027-02-09')).toBe(true) // 설날 대체공휴일
    expect(isRedDay('2027-10-11')).toBe(true) // 한글날 대체공휴일
  })

  it('일요일과 달리 공휴일만 공휴일로 가린다', () => {
    expect(isHoliday('2026-12-25')).toBe(true)
    expect(isHoliday('2026-12-06')).toBe(false)
  })

  it('토요일 공휴일도 대체공휴일과 함께 빨간 날이다', () => {
    expect(isRedDay('2026-08-15')).toBe(true) // 광복절
    expect(isRedDay('2026-10-03')).toBe(true) // 개천절
  })
})

describe('날짜 글자', () => {
  it('짧은 날짜와 요일 이름을 만든다', () => {
    expect(shortDate('2026-12-03')).toBe('12/3')
    expect(weekdayName('2026-12-03')).toBe('목요일')
  })

  it('달력 날짜 칸의 이름과 달 제목을 만든다', () => {
    expect(dayLabel('2027-01-02')).toBe('1월 2일 토요일')
    expect(monthTitle('2026-12')).toBe('2026년 12월')
  })
})

describe('daysUntil', () => {
  it('출발일까지 남은 날을 센다. 당일은 0, 지나면 음수다', () => {
    expect(daysUntil('2026-12-16', '2026-12-13')).toBe(3)
    expect(daysUntil('2026-12-13', '2026-12-13')).toBe(0)
    expect(daysUntil('2026-12-12', '2026-12-13')).toBe(-1)
  })

  it('달과 해를 넘겨도 센다', () => {
    expect(daysUntil('2027-01-02', '2026-12-30')).toBe(3)
  })
})

describe('seoulDateTime', () => {
  it.each([
    ['2026-12-23T15:00:00Z', '2026년 12월 24일 오전 12:00'],
    ['2026-12-24T03:05:00Z', '2026년 12월 24일 오후 12:05'],
    ['2026-12-24T14:59:00Z', '2026년 12월 24일 오후 11:59'],
  ])('%s은 서울 시각으로 %s', (utc, shown) => {
    expect(seoulDateTime(new Date(utc))).toBe(shown)
  })
})
