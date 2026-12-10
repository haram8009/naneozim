import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import type { components } from '@/api/schema'
import TripHero from '../TripHero.vue'

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2026-12-03T09:00:00+09:00'))
})
afterEach(() => vi.useRealTimers())

function badge(dDay: number, startDate: string, endDate: string) {
  const trip = {
    id: 1,
    destination: '도쿄',
    route: 'INTERNATIONAL',
    startDate,
    endDate,
    dDay,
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
