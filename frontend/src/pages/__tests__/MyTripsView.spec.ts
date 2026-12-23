import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createWebHistory, type RouterHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import AppToast from '@/components/molecules/app-toast/AppToast.vue'
import { mockMyTrips } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

type MyTrip = components['schemas']['MyTrip']

const PATH = '/trips/tokyoTrip_42/menu/trips'
let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true, now: new Date('2026-12-22T03:00:00Z') })
})
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

async function open(path = PATH, history: RouterHistory = createMemoryHistory()) {
  router = createAppRouter(history)
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

function tripsRespond(trips: MyTrip[]) {
  server.use(
    http.get('*/api/me/trips', () =>
      HttpResponse.json({ trips } satisfies components['schemas']['MyTripsResponse']),
    ),
  )
}

const text = (el: { text(): string }) => el.text().replace(/\s+/g, ' ')
const sections = (w: VueWrapper) =>
  w.findAll('main section').map((s) => [text(s.get('h2')), ...s.findAll('a').map(text)])

describe('내 여행', () => {
  it('진행 중, 다가오는, 지난 여행으로 나누고 지난 여행은 최근 것부터 보인다', async () => {
    const w = await open()
    expect(w.findAll('main a img')).toHaveLength(mockMyTrips.trips.length)
    expect(w.get('main a time').attributes('datetime')).toBe('2026-12-21')
    expect(sections(w)).toEqual([
      ['진행 중인 여행 1', '도쿄 여행12월 21일 – 24일 · 4명2일차'],
      [
        '다가오는 여행 2',
        '오사카 여행1월 15일 – 18일 · 4명D-24',
        '제주 여행3월 5일 – 7일 · 3명D-73',
      ],
      [
        '지난 여행 2',
        '부산 여행10월 9일 – 11일 · 5명종료',
        '타이베이 여행6월 12일 – 16일 · 2명종료',
      ],
    ])
  })

  it('출발일과 종료일에는 진행 중이고, 없는 묶음은 보이지 않는다', async () => {
    const [, , tokyo] = mockMyTrips.trips
    tripsRespond([
      {
        ...tokyo!,
        trip: {
          ...tokyo!.trip,
          tripName: '졸업 여행',
          startDate: '2026-12-20',
          endDate: '2026-12-22',
          dDay: -2,
        },
      },
      {
        ...tokyo!,
        trip: { ...tokyo!.trip, startDate: '2026-12-22', endDate: '2026-12-23', dDay: 0 },
      },
    ])
    const w = await open()
    expect(sections(w)).toEqual([
      [
        '진행 중인 여행 2',
        '졸업 여행12월 20일 – 22일 · 4명3일차',
        '도쿄 여행12월 22일 – 23일 · 4명1일차',
      ],
    ])
  })

  it('카드를 누르면 그 여행방으로 간다', async () => {
    const w = await open()
    await w
      .findAll('main a')
      .find((a) => a.text().includes('부산'))!
      .trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/busanTrip_12'))
  })

  it("'새 여행방 만들기'로 만들기 화면을 연다", async () => {
    const w = await open()
    await w
      .findAll('a')
      .find((a) => a.text().includes('새 여행방 만들기'))!
      .trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trip-create'))
  })

  it('참여 중인 여행이 없으면 없다고 알리고 만들기는 그대로 둔다', async () => {
    tripsRespond([])
    const w = await open()
    expect(w.get('main').text()).toBe('참여 중인 여행이 없어요.')
    expect(w.text()).toContain('새 여행방 만들기')
  })

  it.each([[[]], [mockMyTrips.trips]])(
    '방 밖에서 열면 여행이 있든 없든 머리글에서 내 계정을 연다',
    async (trips) => {
      tripsRespond(trips)
      const w = await open('/trips')
      await w
        .get('header')
        .findAll('a')
        .find((a) => a.text() === '내 계정')!
        .trigger('click')
      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('account'))
    },
  )

  it('보는 동안 5초마다 다시 불러온다', async () => {
    const w = await open()
    tripsRespond(mockMyTrips.trips.slice(0, 1))
    await vi.advanceTimersByTimeAsync(5000)
    await vi.waitFor(() => expect(sections(w)).toHaveLength(1))
  })

  it('로그인이 풀렸으면(401) 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    server.use(
      http.get('*/api/me/trips', () =>
        HttpResponse.json(
          {
            code: 'UNAUTHENTICATED',
            message: '로그인이 필요해요.',
          } satisfies components['schemas']['ErrorResponse'],
          { status: 401 },
        ),
      ),
    )
    await open()
    expect(goToLogin).toHaveBeenCalledWith(PATH)
  })

  it('불러오지 못하면 토스트로 알리고, 다시 불러오면 목록을 보인다', async () => {
    server.use(http.get('*/api/me/trips', () => HttpResponse.error()))
    const w = await open()
    expect(w.text()).toContain('잠시 후 다시 시도해 주세요.')
    expect(w.text()).not.toContain('참여 중인 여행이 없어요.')
    tripsRespond(mockMyTrips.trips)
    await vi.advanceTimersByTimeAsync(5000)
    await vi.waitFor(() => expect(sections(w)).toHaveLength(3))
  })

  it('방에 묶이지 않은 주소(/trips)로 열면 뒤로 없이 같은 목록을 보인다', async () => {
    const w = await open('/trips')
    expect(router.currentRoute.value.name).toBe('trips')
    expect(w.get('h1').text()).toBe('내 여행')
    expect(w.find('[aria-label="뒤로"]').exists()).toBe(false)
    expect(sections(w)).toHaveLength(3)
  })

  it.each([PATH, '/trips'])(
    '%s에서 연 만들기 화면은 뒤로를 누르면 그 목록으로 돌아간다',
    async (path) => {
      const w = await open(path, createWebHistory())
      await w.get('a[href="/trips/new"]').trigger('click')
      await vi.waitFor(() => expect(w.get('h1').text()).toBe('새 여행방'))
      await w.get('[aria-label="뒤로"]').trigger('click')
      await vi.waitFor(() => expect(router.currentRoute.value.path).toBe(path))
    },
  )

  it.each([PATH, '/trips'])('%s의 토스트는 고정 버튼을 가리지 않게 위로 띄운다', async (path) => {
    const w = await open(path)
    expect(w.getComponent(AppToast).props('aboveTabBar')).toBe(true)
  })

  it('내 여행이 아닌 곳에서 연 만들기 화면에는 뒤로가 없다', async () => {
    const w = await open('/privacy', createWebHistory())
    await router.push('/trips/new')
    await vi.waitFor(() => expect(w.get('h1').text()).toBe('새 여행방'))
    expect(w.find('[aria-label="뒤로"]').exists()).toBe(false)
  })
})
