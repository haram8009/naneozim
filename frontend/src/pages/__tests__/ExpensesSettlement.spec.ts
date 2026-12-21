import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type DOMWrapper, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockExpenses } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { useToastStore } from '@/stores/useToastStore'

type ExpenseListResponse = components['schemas']['ExpenseListResponse']

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
})

/** 보는 멤버는 시온(1). 멤버는 시온 1, 하람 2, 민지 3, 준호 4(mockTripHome). */
async function open() {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push('/trips/tokyoTrip_42/expenses')
  await router.isReady()
  await flushPromises()
  return wrapper
}

function expensesAre(...bodies: ExpenseListResponse[]) {
  let n = 0
  server.use(
    http.get('*/api/trips/:tripId/expenses', () =>
      HttpResponse.json(bodies[Math.min(n++, bodies.length - 1)]),
    ),
  )
}

/** 화면 읽기 프로그램이 읽는 글자. 아바타 첫 글자(aria-hidden)는 빼고 띄어쓰기를 하나로. */
function spoken(element: DOMWrapper<Element>) {
  const copy = element.element.cloneNode(true) as HTMLElement
  copy.querySelectorAll('[aria-hidden="true"]').forEach((node) => node.remove())
  return copy.textContent!.replace(/\s+/g, ' ').trim()
}

function myCard(w: VueWrapper) {
  return w.find('section[aria-label="내 정산"]')
}

/** 내 정산 카드의 두 줄을 띄어 이은 글자. */
const cardText = (w: VueWrapper) =>
  myCard(w)
    .findAll('p')
    .map((p) => p.text())
    .join(' ')

function transfers(w: VueWrapper) {
  const heading = w.findAll('h2').find((h) => h.text() === '송금 목록')
  if (!heading) return null
  return w
    .get(`section[aria-labelledby="${heading.attributes('id')}"]`)
    .findAll('li')
    .map(spoken)
}

function detailsToggle(w: VueWrapper) {
  return w.findAll('button').find((b) => b.text().startsWith('정산 자세히'))
}

/** '정산 자세히'를 펼쳐 멤버 줄마다 글자 칸을 띄어 이은 글자. */
async function detailRows(w: VueWrapper) {
  const toggle = detailsToggle(w)!
  await toggle.trigger('click')
  return w
    .get(`#${toggle.attributes('aria-controls')}`)
    .findAll('li')
    .map((li) =>
      li
        .findAll('span')
        .filter((span) => !span.find('span').exists() && span.attributes('aria-hidden') !== 'true')
        .map((span) => span.text())
        .join(' '),
    )
}

/** 정산 멤버 한 줄. 차액은 낸 돈 − 내 몫. */
const row = (memberId: number, paidWon: number, owedWon: number) => ({
  memberId,
  paidWon,
  owedWon,
  balanceWon: paidWon - owedWon,
})
/** 네 명 모두 같은 돈을 내고 쓴 정산. */
const even = (won: number) => ({
  members: [1, 2, 3, 4].map((id) => row(id, won, won)),
  transfers: [],
})

const toasts = (w: VueWrapper) =>
  w
    .findAll('[role="status"]')
    .map((t) => t.text())
    .filter((t) => t !== '')

describe('경비 · 정산', () => {
  it('내 정산 카드, 송금 목록, 접힌 정산 자세히를 보인다', async () => {
    const w = await open()
    expect(cardText(w)).toBe('시온 님은 583,000원 받아요')
    expect(transfers(w)).toEqual([
      '준호 님이 시온 님에게 321,000원',
      '하람 님이 시온 님에게 201,000원',
      '민지 님이 시온 님에게 61,000원',
    ])
    expect(detailsToggle(w)!.attributes('aria-expanded')).toBe('false')
    expect(await detailRows(w)).toEqual([
      '시온 낸 돈 904,000 내 몫 321,000 583,000원 받아요',
      '하람 낸 돈 120,000 내 몫 321,000 201,000원 보내요',
      '민지 낸 돈 260,000 내 몫 321,000 61,000원 보내요',
      '준호 낸 돈 0 내 몫 321,000 321,000원 보내요',
    ])
  })

  it('NT44 하람이 낸 100,000원을 셋이 나누면 서버가 준 대로 하람 33,334원, 나머지에게서 33,333원씩 받는다', async () => {
    const [rentcar] = mockExpenses().items
    expensesAre({
      items: [{ ...rentcar!, title: '렌터카', amountWon: 100000, payerMemberId: 2, shareCount: 3 }],
      tripAmountWon: 100000,
      members: mockExpenses().members,
      settlement: {
        members: [row(1, 0, 0), row(2, 100000, 33334), row(3, 0, 33333), row(4, 0, 33333)],
        transfers: [3, 4].map((from) => ({ fromMemberId: from, toMemberId: 2, amountWon: 33333 })),
      },
    })
    const w = await open()
    expect(cardText(w)).toBe('시온 님은 송금할 것이 없어요')
    expect(transfers(w)).toEqual([
      '민지 님이 하람 님에게 33,333원',
      '준호 님이 하람 님에게 33,333원',
    ])
    expect(await detailRows(w)).toEqual([
      '시온 낸 돈 0 내 몫 0 송금할 것이 없어요',
      '하람 낸 돈 100,000 내 몫 33,334 66,666원 받아요',
      '민지 낸 돈 0 내 몫 33,333 33,333원 보내요',
      '준호 낸 돈 0 내 몫 33,333 33,333원 보내요',
    ])
  })

  it('NT47 지출이 없으면 송금할 것이 없다고 하고 송금 목록·정산 자세히·송금 버튼·계좌 입력란이 없다', async () => {
    expensesAre({
      items: [],
      tripAmountWon: 0,
      members: mockExpenses().members,
      settlement: even(0),
    })
    const w = await open()
    expect(cardText(w)).toBe('시온 님은 송금할 것이 없어요')
    expect(transfers(w)).toBeNull()
    expect(detailsToggle(w)).toBeUndefined()
    expect(w.findAll('button').map((b) => b.text())).not.toContain('송금')
    expect(w.find('main input').exists()).toBe(false)
  })

  it('NT47 모두 똑같이 냈으면 송금 목록이 없고 멤버마다 송금할 것이 없다', async () => {
    expensesAre({ ...mockExpenses(), settlement: even(321000) })
    const w = await open()
    expect(cardText(w)).toBe('시온 님은 송금할 것이 없어요')
    expect(transfers(w)).toBeNull()
    expect(await detailRows(w)).toEqual([
      '시온 낸 돈 321,000 내 몫 321,000 송금할 것이 없어요',
      '하람 낸 돈 321,000 내 몫 321,000 송금할 것이 없어요',
      '민지 낸 돈 321,000 내 몫 321,000 송금할 것이 없어요',
      '준호 낸 돈 321,000 내 몫 321,000 송금할 것이 없어요',
    ])
    expect(w.find('main input').exists()).toBe(false)
  })

  it('NT46 정산 결과가 없으면 정산 부분을 숨기고 토스트를 한 번 띄운다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    expensesAre({ ...mockExpenses(), settlement: null })
    const w = await open()
    expect(myCard(w).exists()).toBe(false)
    expect(transfers(w)).toBeNull()
    expect(detailsToggle(w)).toBeUndefined()
    expect(toasts(w)).toEqual(['정산을 계산하지 못했어요. 잠시 뒤 다시 열어 주세요.'])

    // 5초 뒤 다시 불러도 여전히 없으면 토스트를 다시 띄우지 않는다.
    const show = vi.spyOn(useToastStore(), 'show')
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(show).not.toHaveBeenCalled()
  })

  it('보는 중에 정산 결과가 없어지면 정산 부분을 숨기고 토스트를 띄운다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    expensesAre(mockExpenses(), { ...mockExpenses(), settlement: null })
    const w = await open()
    expect(toasts(w)).toEqual([])
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(myCard(w).exists()).toBe(false)
    expect(toasts(w)).toEqual(['정산을 계산하지 못했어요. 잠시 뒤 다시 열어 주세요.'])
  })

  it('정산 결과가 다시 오면 정산 부분을 보인다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    expensesAre({ ...mockExpenses(), settlement: null }, mockExpenses())
    const w = await open()
    expect(myCard(w).exists()).toBe(false)
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(cardText(w)).toBe('시온 님은 583,000원 받아요')
    expect(transfers(w)).toHaveLength(3)
  })
})
