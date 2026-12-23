import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type Home = components['schemas']['TripHomeResponse']
type MyItems = components['schemas']['MyItemsResponse']

const HOME = '/trips/tokyoTrip_42'
const MINE = '/trips/tokyoTrip_42/my-items'
const CONFIRM_ANYWAY = '가져갈 짐이 없으면 이대로 확정해도 돼요.'

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
})

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function homeHas(count: number, tripId = 'tokyoTrip_42') {
  const home: Home = mockTripHome(tripId)
  home.sharedItems = home.sharedItems.filter((item) => !item.checked).slice(0, count)
  home.sharedProgress = { checkedCount: 0, totalCount: count }
  server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
}

function mineHas(count: number, change: Partial<MyItems> = {}) {
  const body: MyItems = { ...mockMyItems(), ...change }
  body.items = body.items.slice(0, count)
  server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(body)))
}

const button = (w: VueWrapper, name: string) => w.findAll('button').find((b) => b.text() === name)
const link = (w: VueWrapper, name: string) => w.findAll('a').find((a) => a.text() === name)

describe('공용 짐이 없는 홈', () => {
  it('안내와 첫 공용 짐 추가를 보이고 누르면 추가 화면으로 간다', async () => {
    homeHas(0)
    const { router, wrapper } = await open(HOME)
    expect(wrapper.text()).toContain('아직 공용 짐이 없어요')
    expect(wrapper.text()).not.toContain('0/0')
    expect(wrapper.find('[role="progressbar"][aria-label="공용 짐 챙김"]').exists()).toBe(false)
    expect(button(wrapper, '자동 분배하기')).toBeUndefined()

    await link(wrapper, '첫 공용 짐 추가')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('shared-item-create'))
  })

  it('공용 짐이 하나라도 있으면 지금처럼 챙김 수와 막대를 보인다', async () => {
    homeHas(1)
    const { wrapper } = await open(HOME)
    expect(wrapper.text()).toContain('0/1 챙김')
    expect(wrapper.find('[role="progressbar"][aria-label="공용 짐 챙김"]').exists()).toBe(true)
    expect(button(wrapper, '자동 분배하기')).toBeDefined()
    expect(wrapper.text()).not.toContain('아직 공용 짐이 없어요')
    expect(link(wrapper, '첫 공용 짐 추가')).toBeUndefined()
  })
})

it('자동 분배를 보는 사이 공용 짐이 모두 지워지면 닫을 때 화면 제목으로 포커스를 옮긴다', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  const { wrapper } = await open('/trips/autoTrip_271')
  await button(wrapper, '자동 분배하기')!.trigger('click')
  await vi.waitFor(() => expect(wrapper.find('[role="dialog"]').exists()).toBe(true))

  homeHas(0, 'autoTrip_271')
  await vi.advanceTimersByTimeAsync(5000)
  await vi.waitFor(() => expect(wrapper.text()).toContain('아직 공용 짐이 없어요'))
  const dialog = wrapper.get('[role="dialog"]')
  await dialog
    .findAll('button')
    .find((b) => /^(취소|닫기|직접 정하기)$/.test(b.text()))!
    .trigger('click')
  await flushPromises()
  expect(document.activeElement?.textContent).toBe('여행방 홈')
})

describe('짐이 없는 내 짐', () => {
  it('NT35 안내와 첫 짐 추가를 보이고 누르면 추가 화면으로 간다', async () => {
    mineHas(0)
    const { router, wrapper } = await open(MINE)
    expect(wrapper.text()).toContain('아직 짐이 없어요')
    expect(wrapper.text()).toContain('옷·충전기처럼 내가 가져갈 짐을 넣어 주세요.')
    expect(wrapper.text()).toContain(CONFIRM_ANYWAY)
    expect(wrapper.text()).not.toContain('짐 0개')
    expect(wrapper.text()).not.toContain('가방별')

    await link(wrapper, '첫 짐 추가')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('my-item-create'))
  })

  it('짐이 없어도 목록을 확정할 수 있다', async () => {
    mineHas(0)
    let confirmed = 0
    server.use(
      http.post('*/api/trips/:tripId/me/confirmation', () => {
        confirmed++
        return HttpResponse.json({ confirmedAt: '2026-12-24T09:00:00Z' })
      }),
    )
    const { wrapper } = await open(MINE)
    await button(wrapper, '목록 확정')!.trigger('click')
    await vi.waitFor(() => expect(confirmed).toBe(1))
  })

  it.each<[string, Partial<MyItems>]>([
    [
      '허용량을 넣지 않았으면',
      { baggage: null, confirmBlockers: [{ type: 'BAGGAGE_MISSING', itemId: null }] },
    ],
    ['이미 확정했으면', { confirmedAt: '2026-12-24T09:00:00Z' }],
  ])('%s 확정해도 된다고 하지 않는다', async (_, change) => {
    mineHas(0, change)
    const { wrapper } = await open(MINE)
    expect(link(wrapper, '첫 짐 추가')).toBeDefined()
    expect(wrapper.text()).not.toContain(CONFIRM_ANYWAY)
  })

  it('짐이 하나라도 있으면 지금처럼 개수와 보기 전환을 보인다', async () => {
    mineHas(1)
    const { wrapper } = await open(MINE)
    expect(wrapper.text()).toContain('짐 1개')
    expect(wrapper.text()).toContain('가방별')
    expect(link(wrapper, '첫 짐 추가')).toBeUndefined()
  })
})

describe('짐을 아직 모를 때', () => {
  it.each([
    [HOME, '*/api/trips/:tripId'],
    [MINE, '*/api/trips/:tripId/me/items'],
  ])('%s 불러오는 중이거나 실패하면 빈 안내를 보이지 않는다', async (path, url) => {
    server.use(http.get(url, () => delay('infinite')))
    const loading = await open(path)
    expect(loading.wrapper.text()).not.toMatch(/아직 (공용 )?짐이 없어요/)
    loading.wrapper.unmount()

    server.use(
      http.get(url, () =>
        HttpResponse.json(
          { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
          { status: 500 },
        ),
      ),
    )
    const failed = await open(path)
    expect(failed.wrapper.text()).toContain('잠시 후 다시 시도해 주세요.')
    expect(failed.wrapper.text()).not.toMatch(/아직 (공용 )?짐이 없어요/)
  })
})
