import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { deferred } from '@/__tests__/deferred'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockMemberItems, mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

type ErrorResponse = components['schemas']['ErrorResponse']

/** 응답마다 달라지는 글자로 몇 번째 응답이 보이는지 가린다. */
const CITIES = ['오사카', '도쿄', '삿포로', '후쿠오카', '나고야', '교토']

const screens = [
  {
    name: '여행방 홈',
    path: '/trips/tokyoTrip_42',
    url: '*/api/trips/:tripId',
    body: (n: number) => {
      const home = mockTripHome('tokyoTrip_42')
      return { ...home, trip: { ...home.trip, destination: CITIES[n] } }
    },
    shown: (n: number) => `${CITIES[n]} 여행`,
  },
  {
    name: '내 짐',
    path: '/trips/tokyoTrip_42/my-items',
    url: '*/api/trips/:tripId/me/items',
    body: (n: number) => {
      const myItems = mockMyItems()
      return { ...myItems, items: myItems.items.slice(n) }
    },
    shown: (n: number) => `짐 ${mockMyItems().items.length - n}개`,
  },
  {
    name: '다른 멤버의 짐',
    path: '/trips/tokyoTrip_42/members/2',
    url: '*/api/trips/:tripId/members/:memberId/items',
    body: (n: number) => ({
      ...mockMemberItems('tokyoTrip_42', 2),
      visibleItems: [{ name: CITIES[n]!, quantity: 1, weightG: 100 }],
    }),
    shown: (n: number) => CITIES[n]!,
  },
]

type Screen = (typeof screens)[number]

let visibility: DocumentVisibilityState = 'visible'
function setVisibility(state: DocumentVisibilityState) {
  visibility = state
  document.dispatchEvent(new Event('visibilitychange'))
}

let wrapper: VueWrapper | undefined
beforeEach(() => {
  // setInterval만 가짜로 둔다. MSW와 약속은 진짜 시간으로 흐른다.
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
  visibility = 'visible'
  vi.spyOn(document, 'visibilityState', 'get').mockImplementation(() => visibility)
})
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.restoreAllMocks()
})

/**
 * n번째(0부터) 요청에 n번째 응답을 준다. hold[n]이 있으면 그 약속이 풀릴 때까지 기다리고,
 * fail에 든 요청은 500으로 답한다.
 */
function serve(
  screen: Screen,
  { hold = {}, fail = [] }: { hold?: Record<number, Promise<void>>; fail?: number[] } = {},
) {
  const requests = { count: 0 }
  server.use(
    http.get(screen.url, async () => {
      const n = requests.count++
      await hold[n]
      if (fail.includes(n))
        return HttpResponse.json(
          {
            code: 'INTERNAL_ERROR',
            message: '잠시 후 다시 시도해 주세요.',
          } satisfies ErrorResponse,
          { status: 500 },
        )
      return HttpResponse.json(screen.body(n))
    }),
  )
  return requests
}

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

async function tick() {
  vi.advanceTimersByTime(5000)
  await flushPromises()
}

describe.each(screens)('$name 5초 새로고침', (screen) => {
  it('NT38 5초마다 다시 불러 다른 멤버의 변경을 보여 준다', async () => {
    serve(screen)
    const { wrapper } = await open(screen.path)
    expect(wrapper.text()).toContain(screen.shown(0))

    await tick()
    await vi.waitFor(() => expect(wrapper.text()).toContain(screen.shown(1)))
    await tick()
    await vi.waitFor(() => expect(wrapper.text()).toContain(screen.shown(2)))
  })

  it('다시 불러오다 실패하면 토스트를 띄우고 보이던 내용을 둔다', async () => {
    serve(screen, { fail: [1] })
    const { wrapper } = await open(screen.path)

    await tick()
    await vi.waitFor(() =>
      expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.'),
    )
    expect(wrapper.text()).toContain(screen.shown(0))
  })

  it('다시 불러오다 여행방을 찾을 수 없으면 토스트를 띄우고 사이트 입구로 간다', async () => {
    const { router, wrapper } = await open(screen.path)
    const body = {
      code: 'TRIP_NOT_FOUND',
      message: '여행방을 찾을 수 없어요.',
    } satisfies ErrorResponse
    server.use(http.get(screen.url, () => HttpResponse.json(body, { status: 404 })))

    await tick()
    await vi.waitFor(() =>
      expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.'),
    )
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
  })

  it('다시 불러오다 로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    await open(screen.path)
    const body = { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse
    server.use(http.get(screen.url, () => HttpResponse.json(body, { status: 401 })))
    vi.mocked(goToLogin).mockClear()

    await tick()
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith(screen.path))
  })

  it('화면을 떠나면 더 부르지 않는다', async () => {
    const requests = serve(screen)
    const { router } = await open(screen.path)

    // 아무것도 부르지 않는 화면으로 떠난다. 경비 화면은 홈도 부른다(#35).
    await router.push('/trips/new')
    await flushPromises()
    await tick()
    setVisibility('hidden')
    setVisibility('visible')
    await flushPromises()
    expect(requests.count).toBe(1)
  })

  it.each([
    ['성공해도 돌아와서 받은 최신 내용을 되돌리지', []],
    ['실패해도 오류를 띄우지', [1]],
  ])('먼저 시작한 조회가 늦게 %s 않는다', async (_, fail) => {
    const release = deferred()
    serve(screen, { hold: { 1: release.promise }, fail })
    const { wrapper } = await open(screen.path)

    await tick() // 1번 요청(5초)은 붙잡혀 있고, 그동안 보이던 내용을 비우지 않는다
    expect(wrapper.text()).toContain(screen.shown(0))
    setVisibility('hidden')
    setVisibility('visible') // 2번 요청(돌아옴)은 바로 간다
    await flushPromises()
    await vi.waitFor(() => expect(wrapper.text()).toContain(screen.shown(2)))

    release.resolve()
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('')
    expect(wrapper.text()).toContain(screen.shown(2))
  })
})

describe('폼 화면은 다시 부르지 않는다', () => {
  it.each([
    ['내 짐 추가', '/trips/tokyoTrip_42/my-items/new', screens[1]!],
    ['수하물 허용량', '/trips/tokyoTrip_42/my-items/baggage', screens[1]!],
    ['공용 짐 추가', '/trips/tokyoTrip_42/shared-items/new', screens[0]!],
    ['내 짐 수정', `/trips/tokyoTrip_42/my-items/${mockMyItems().items[5]!.item.id}`, screens[1]!],
    [
      '공용 짐 수정',
      `/trips/tokyoTrip_42/shared-items/${mockTripHome('tokyoTrip_42').sharedItems[0]!.id}`,
      screens[0]!,
    ],
  ])('%s 화면은 5초가 지나도 고치는 내용을 덮을 조회를 하지 않는다', async (_, path, screen) => {
    const requests = serve(screen)
    await open(path)
    await tick()
    setVisibility('hidden')
    setVisibility('visible')
    await flushPromises()
    expect(requests.count).toBe(1)
  })
})
