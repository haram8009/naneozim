import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import type { components } from '@/api/schema'
import TripHero from './TripHero.vue'

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2026-12-03T09:00:00+09:00'))
})
afterEach(() => vi.useRealTimers())

function badge(dDay: number, startDate: string, endDate: string) {
  const trip = {
    id: 'firstTrip_01',
    destination: '도쿄',
    route: 'INTERNATIONAL',
    startDate,
    endDate,
    dDay,
    betaCohort: 'REAL',
  } satisfies components['schemas']['TripSummary']
  return mount(TripHero, { props: { trip, memberCount: 2 } }).text()
}

describe('여행 카드 D-day 배지 (log 12/11)', () => {
  it('NT01 출발 전에는 남은 날을 D-n으로 보인다', () => {
    expect(badge(3, '2026-12-06', '2026-12-08')).toContain('D-3')
  })

  it('출발 당일에는 D-DAY를 보인다', () => {
    expect(badge(0, '2026-12-03', '2026-12-05')).toContain('D-DAY')
  })

  it('출발 다음 날부터 종료일까지는 여행 중을 보인다', () => {
    expect(badge(-1, '2026-12-02', '2026-12-03')).toContain('여행 중')
  })

  it('종료일이 지나면 배지를 숨긴다', () => {
    const text = badge(-3, '2026-11-30', '2026-12-02')
    expect(text).not.toMatch(/D-|여행 중/)
  })
})

describe('정사각 여행 카드 (초대 미리보기, Figma TripHero shape=square)', () => {
  const trip = { destination: '도쿄', startDate: '2026-12-06', endDate: '2026-12-08', dDay: 3 }

  it('목적지·날짜·배지를 보이고 인원은 보이지 않는다', () => {
    const text = mount(TripHero, { props: { trip, shape: 'square' } }).text()
    expect(text).toContain('도쿄 여행')
    expect(text).toContain('12월 6일 – 8일')
    expect(text).toContain('D-3')
    expect(text).not.toContain('명')
  })
})

it.each(['compact', 'square', 'banner'] as const)(
  '%s 카드에 선택한 여행 그림을 표시한다',
  async (shape) => {
    const trip = { destination: '제주', startDate: '2026-12-06', endDate: '2026-12-08', dDay: 3 }
    const w = mount(TripHero, { props: { trip, shape } })
    const image = () => w.get('img').attributes('src')
    const fallback = image()
    await w.setProps({ trip: { ...trip, coverId: 20 } })
    expect(image()).toBe(shape === 'banner' ? '/trip-covers/wide/20.webp' : '/trip-covers/20.svg')
    await w.setProps({ trip: { ...trip, coverId: null } })
    expect(image()).toBe(fallback)
  },
)
