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
  members: [],
  settlement: { members: [], transfers: [] },
}

/** 제목이 '지출'로 시작하는 목록의 줄마다 보이는 글자 조각(제목, 배지, 결제자, 금액). */
function rows(w: VueWrapper) {
  const list = w.findAll('section[aria-labelledby]').find((s) =>
    w
      .get(`[id="${s.attributes('aria-labelledby')}"]`)
      .text()
      .startsWith('지출'),
  )
  return (list?.findAll('li') ?? []).map((li) =>
    li
      .findAll('span')
      .filter((span) => !span.find('span').exists() && span.text() !== '')
      .map((span) => span.text())
      .join(' '),
  )
}

/** 홈 조회 수를 세며 bodies를 차례로 준다. 마지막 것은 계속 준다. */
function homeIs(...bodies: ReturnType<typeof mockTripHome>[]) {
  const calls = { count: 0 }
  server.use(
    http.get('*/api/trips/:tripId', () =>
      HttpResponse.json(bodies[Math.min(calls.count++, bodies.length - 1)]),
    ),
  )
  return calls
}

describe('경비', () => {
  it('여행 금액과 지출·멤버 수, 서버가 준 차례대로 지출 줄을 보인다', async () => {
    const w = (await open()).wrapper
    expect(w.text()).toContain('여행 금액')
    expect(w.text()).toContain('1,284,000원')
    expect(w.text()).toContain('지출 4건 · 멤버 4명')
    expect(w.findAll('h2').map((h) => h.text())).toEqual(['송금 목록', '지출 4건'])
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

  it('다시 부른 지출의 결제자가 처음 보는 멤버면 홈을 다시 불러 이름을 채운다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    const home = mockTripHome(42)
    homeIs(home, {
      ...home,
      members: [...home.members, { ...home.members[0]!, memberId: 5, name: '서연' }],
    })
    const base = mockExpenses()
    expensesAre(base, { ...base, items: [{ ...base.items[0]!, payerMemberId: 5 }] })
    const w = (await open()).wrapper
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(rows(w)[0]).toBe('숙소 3박 서연 결제 · 4명 880,000원')
    expect(w.text()).toContain('지출 1건 · 멤버 5명')
  })

  it('홈에 없는 결제자는 나간 멤버로 보이고 그 멤버로 홈을 다시 부르지 않는다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    const calls = homeIs(mockTripHome(42))
    const base = mockExpenses()
    expensesAre({ ...base, items: [{ ...base.items[0]!, payerMemberId: 9 }] })
    const w = (await open()).wrapper
    expect(rows(w)[0]).toBe('숙소 3박 나간 멤버 결제 · 4명 880,000원')
    await vi.advanceTimersByTimeAsync(10000)
    await flushPromises()
    expect(calls.count).toBe(1)
  })

  it('지출 없이 새 멤버가 참여하면 다음 조회에서 멤버 수를 바꾼다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    const home = mockTripHome(42)
    homeIs(home, {
      ...home,
      members: [...home.members, { ...home.members[0]!, memberId: 5, name: '서연' }],
    })
    const base = mockExpenses()
    const joined = {
      ...base,
      settlement: {
        ...base.settlement,
        members: [
          ...base.settlement.members,
          { memberId: 5, paidWon: 0, owedWon: 0, balanceWon: 0 },
        ],
      },
    }
    expensesAre(base, joined)
    const w = (await open()).wrapper
    expect(w.text()).toContain('멤버 4명')
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(w.text()).toContain('지출 4건 · 멤버 5명')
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

  it('로그인이 풀렸으면 경비 화면으로 돌아오게 로그인으로 보낸다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/expenses', () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
          { status: 401 },
        ),
      ),
    )
    await open()
    expect(goToLogin).toHaveBeenCalledWith('/trips/42/expenses')
  })

  it('홈을 처음 불러오다 실패하면 다음 차례에 홈부터 다시 불러 목록을 보인다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    let homeCalls = 0
    server.use(
      http.get('*/api/trips/:tripId', () =>
        homeCalls++ === 0
          ? HttpResponse.json(
              { code: 'INTERNAL_ERROR', message: '잠시 뒤 다시 시도해 주세요.' } as ErrorResponse,
              { status: 500 },
            )
          : HttpResponse.json(mockTripHome(42)),
      ),
    )
    const w = (await open()).wrapper
    expect(w.text()).not.toContain('여행 금액')
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(rows(w)).toHaveLength(4)
  })

  it('NT08 멤버가 아닌 여행방이면 토스트를 한 번만 띄우고 사이트 입구로 보낸다', async () => {
    const notFound = () =>
      HttpResponse.json(
        { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' } satisfies ErrorResponse,
        { status: 404 },
      )
    server.use(
      http.get('*/api/trips/:tripId', notFound),
      http.get('*/api/trips/:tripId/expenses', notFound),
    )
    const { router, wrapper: w } = await open()
    await flushPromises()
    expect(w.findAll('[role="status"]').map((t) => t.text())).toEqual(['여행방을 찾을 수 없어요.'])
    await vi.waitFor(() => expect(router.currentRoute.value.name).not.toBe('expenses'))
  })

  it('NT46 정산을 계산하지 못했어도(settlement null) 여행 금액과 지출 목록은 보인다', async () => {
    expensesAre({ ...mockExpenses(), settlement: null })
    const w = (await open()).wrapper
    expect(w.text()).toContain('1,284,000원')
    expect(rows(w)).toHaveLength(4)
  })
})
