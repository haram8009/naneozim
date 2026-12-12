import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockExpenses, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

type ExpenseListResponse = components['schemas']['ExpenseListResponse']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

async function open(path = '/trips/42/expenses') {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function expensesAre(...bodies: ExpenseListResponse[]) {
  let n = 0
  server.use(
    http.get('*/api/trips/:tripId/expenses', () =>
      HttpResponse.json(bodies[Math.min(n++, bodies.length - 1)]),
    ),
  )
}

const empty: ExpenseListResponse = {
  items: [],
  tripAmountWon: 0,
  settlement: { members: [], transfers: [] },
}

/** 지출 목록의 줄마다 보이는 글자. */
function rows(w: VueWrapper) {
  const list = w
    .findAll('section')
    .find((s) => s.find('h2').exists() && s.get('h2').text().startsWith('지출'))
  // 줄 안의 글자 조각(제목, 배지, 결제자, 금액)을 띄어 이어 붙인다.
  return (list?.findAll('li') ?? []).map((li) =>
    li
      .findAll('span')
      .filter((span) => !span.find('span').exists() && span.text() !== '')
      .map((span) => span.text())
      .join(' '),
  )
}

describe('경비', () => {
  it('NT39 여행 금액과 지출·멤버 수, 서버가 준 차례대로 지출 줄을 보인다', async () => {
    const w = (await open()).wrapper
    expect(w.text()).toContain('여행 금액')
    expect(w.text()).toContain('1,284,000원')
    expect(w.text()).toContain('지출 4건 · 멤버 4명')
    expect(w.get('h2').text()).toBe('지출 4건')
    expect(rows(w)).toEqual([
      '숙소 3박 시온 결제 · 4명 880,000원',
      '이자카야 저녁 민지 결제 · 4명 260,000원',
      '공항철도 하람 결제 · 4명 120,000원',
      '110V 어댑터 공용 짐 구매 시온 결제 · 4명 24,000원',
    ])
  })

  it('지출이 없으면 0원과 안내를 보이고 목록은 두지 않는다', async () => {
    expensesAre(empty)
    const w = (await open()).wrapper
    expect(w.text()).toContain('0원')
    expect(w.text()).toContain('지출 0건 · 멤버 4명')
    expect(w.text()).toContain('아직 등록된 지출이 없어요')
    expect(w.text()).toContain(
      '숙소비·식비처럼 함께 쓴 돈을 넣으면 누가 누구에게 얼마 보낼지 계산해 드려요.',
    )
    expect(rows(w)).toEqual([])
  })

  it('불러오는 동안은 여행 금액과 목록을 비워 둔다', async () => {
    server.use(http.get('*/api/trips/:tripId/expenses', () => new Promise<never>(() => {})))
    const w = (await open()).wrapper
    expect(w.get('h1').text()).toBe('경비')
    expect(w.text()).not.toContain('여행 금액')
    expect(w.text()).not.toContain('아직 등록된 지출이 없어요')
  })

  it('결제자가 홈에 없는 새 멤버면 홈을 다시 불러 이름을 채운다', async () => {
    const home = mockTripHome(42)
    const joined = {
      ...home,
      members: [...home.members, { ...home.members[0]!, memberId: 5, name: '서연' }],
    }
    let homeCalls = 0
    server.use(
      http.get('*/api/trips/:tripId', () => HttpResponse.json(homeCalls++ === 0 ? home : joined)),
    )
    const base = mockExpenses()
    expensesAre({ ...base, items: [{ ...base.items[0]!, payerMemberId: 5 }] })
    const w = (await open()).wrapper
    await flushPromises()
    expect(rows(w)[0]).toBe('숙소 3박 서연 결제 · 4명 880,000원')
    expect(w.text()).toContain('지출 1건 · 멤버 5명')
  })

  it('5초마다 다시 불러 다른 멤버가 넣은 지출을 보인다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    const base = mockExpenses()
    expensesAre({ ...base, items: base.items.slice(1), tripAmountWon: 404000 }, base)
    const w = (await open()).wrapper
    expect(rows(w)).toHaveLength(3)
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(rows(w)).toHaveLength(4)
    expect(w.text()).toContain('1,284,000원')
  })

  it('불러오다 실패하면 서버의 문구를 토스트로 보인다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/expenses', () =>
        HttpResponse.json(
          { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' } satisfies ErrorResponse,
          { status: 404 },
        ),
      ),
    )
    const w = (await open()).wrapper
    expect(w.get('[role="status"]').text()).toContain('여행방을 찾을 수 없어요.')
  })
})
