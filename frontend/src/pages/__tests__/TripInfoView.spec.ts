import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createWebHistory, type RouterHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

let router: ReturnType<typeof createAppRouter>
const HOME = '/trips/tokyoTrip_42'

async function open(path: string, history: RouterHistory = createMemoryHistory()) {
  router = createAppRouter(history)
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

function tripResponds(change: (home: components['schemas']['TripHomeResponse']) => void) {
  const home: components['schemas']['TripHomeResponse'] = mockTripHome('tokyoTrip_42')
  change(home)
  server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
}

function tripFails(status: number, code: components['schemas']['ErrorCode'], message: string) {
  server.use(
    http.get('*/api/trips/:tripId', () =>
      HttpResponse.json({ code, message } satisfies components['schemas']['ErrorResponse'], {
        status,
      }),
    ),
  )
}

const link = (w: VueWrapper, text: string) => w.findAll('a').find((a) => a.text().trim() === text)!

/** 화면을 불러올 때까지 기다린다. */
const arrive = (name: string, title: string) =>
  vi.waitFor(() => {
    expect(router.currentRoute.value.name).toBe(name)
    expect(wrapper!.get('h1').text()).toBe(title)
  })

const card = (w: VueWrapper) => w.get(`main a[href="${HOME}/menu/info"]`)
const asRole = (isHost: boolean) =>
  tripResponds((home) => {
    home.me = { memberId: isHost ? 1 : 2, isHost }
  })

describe('홈에서 방 정보로 가는 길', () => {
  it("앱 바에는 '초대'만 있고 메뉴가 없다", async () => {
    const w = await open(HOME)
    expect(
      w
        .get('header')
        .findAll('a, button')
        .map((e) => e.text()),
    ).toEqual(['초대'])
  })

  it.each([
    ['방장', true],
    ['멤버', false],
  ])('%s이 방 카드를 누르면 방 정보에서 멤버 관리까지 보인다', async (_role, isHost) => {
    asRole(isHost)
    const w = await open(HOME)
    expect(card(w).text()).toContain('도쿄 여행')
    await card(w).trigger('click')
    await arrive('trip-info', '방 정보')
    await vi.waitFor(() => expect(w.get('main').text()).toContain('방 나가기'))
    const text = w.get('main').text()
    expect(text.indexOf('멤버 4/6')).toBeGreaterThan(text.indexOf('3박 4일'))
    // 방장 전용 줄은 방장에게만 보인다.
    expect(text.includes('방장 넘기기')).toBe(isHost)
    await w.get('a[aria-label="뒤로"]').trigger('click')
    await arrive('trip-home', '여행방 홈')
  })

  it('방 정보에서 브라우저 뒤로 오면 방 카드로 포커스가 온다', async () => {
    const w = await open(HOME, createWebHistory())
    await card(w).trigger('click')
    await arrive('trip-info', '방 정보')
    router.back()
    await arrive('trip-home', '여행방 홈')
    await vi.waitFor(() => expect(document.activeElement).toBe(card(w).element))
  })

  it('방장 넘기기에서 브라우저 뒤로 오면 누른 줄로 포커스가 온다', async () => {
    const w = await open(`${HOME}/menu/info`, createWebHistory())
    await link(w, '방장 넘기기').trigger('click')
    await arrive('host-transfer', '방장 넘기기')
    router.back()
    await arrive('trip-info', '방 정보')
    await vi.waitFor(() => expect(document.activeElement?.textContent?.trim()).toBe('방장 넘기기'))
  })

  it('멤버 시트가 열리면 앱 바와 여행 정보, 멤버 목록을 막고 닫으면 푼다', async () => {
    const w = await open(`${HOME}/menu/info`)
    const blocked = (selector: string) => w.get(selector).element.closest('[inert="true"]') !== null
    const all = () => ['header', 'main h2', 'main ul'].map(blocked)
    expect(all()).toEqual([false, false, false])
    await w.get('main li button').trigger('click')
    expect(all()).toEqual([true, true, true])
    expect(blocked('[role="dialog"]')).toBe(false)
    await w.get('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    await flushPromises()
    expect(all()).toEqual([false, false, false])
  })

  it.each([
    ['/menu', HOME],
    ['/menu/members', `${HOME}/menu/info`],
    ['/manage', `${HOME}/menu/info`],
    ['/manage/host', `${HOME}/menu/info`],
  ])('없앤 주소 %s를 열면 %s로 간다', async (old, to) => {
    await open(HOME + old)
    expect(router.currentRoute.value.fullPath).toBe(to)
  })
})

describe('방 정보', () => {
  it.each([true, false])('여행명, 국내·국제, 일정을 보인다 (방장 %s)', async (isHost) => {
    tripResponds((home) => {
      home.me = { memberId: isHost ? 1 : 2, isHost }
      Object.assign(home.trip, {
        tripName: '졸업 여행',
        route: 'INTERNATIONAL',
        startDate: '2026-12-03',
        endDate: '2026-12-06',
      })
    })
    const w = await open(`${HOME}/menu/info`)
    const main = w.get('main')
    expect(main.get('h2').text()).toBe('졸업 여행')
    expect(main.text()).toContain('도쿄')
    expect(main.text()).toContain('국제')
    expect(main.text()).toContain('12월 3일 – 12월 6일 · 3박 4일')
  })

  it.each([true, false])(
    '보는 동안 방장이 바뀌면 수정 연필을 지금 역할대로 보인다 (방장이 됨 %s)',
    async (becomesHost) => {
      vi.useFakeTimers({ shouldAdvanceTime: true })
      tripResponds((home) => {
        home.me = { memberId: 1, isHost: !becomesHost }
      })
      const w = await open(`${HOME}/menu/info`)
      const pencil = () => w.find('a[aria-label="여행 정보 수정"]').exists()
      expect(pencil()).toBe(!becomesHost)
      tripResponds((home) => {
        home.me = { memberId: 1, isHost: becomesHost }
      })
      await vi.advanceTimersByTimeAsync(5000)
      await flushPromises()
      expect(pencil()).toBe(becomesHost)
    },
  )

  it('국내 여행이면 국내로 보인다', async () => {
    tripResponds((home) => {
      home.trip.route = 'DOMESTIC'
    })
    const w = await open(`${HOME}/menu/info`)
    expect(w.get('main').text()).toContain('국내')
  })
})

describe('방 정보의 여행방 접근', () => {
  const path = '/menu/info'

  it('로그인이 풀렸으면(401) 이 화면 주소를 들고 로그인으로 보낸다', async () => {
    tripFails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    await open(HOME + path)
    expect(goToLogin).toHaveBeenCalledWith(HOME + path)
  })

  it('보는 동안 내보내졌으면(404) 서버 문구를 띄우고 내 여행으로 간다', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const w = await open(HOME + path)
    tripFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    await vi.advanceTimersByTimeAsync(5000)
    await vi.waitFor(() => {
      expect(w.text()).toContain('여행방을 찾을 수 없어요.')
      expect(router.currentRoute.value.name).toBe('trips')
    })
  })
})
