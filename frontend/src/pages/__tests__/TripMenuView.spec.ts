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

async function open(path = `${HOME}/menu`, history: RouterHistory = createMemoryHistory()) {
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

describe('메뉴', () => {
  it("홈의 '초대' 옆 '메뉴'로 열고, 뒤로 가면 홈으로 돌아온다", async () => {
    const w = await open(HOME)
    await link(w, '메뉴').trigger('click')
    await arrive('trip-menu', '메뉴')
    expect(document.title).toContain('메뉴')
    await w.get('a[aria-label="뒤로"]').trigger('click')
    await arrive('trip-home', '여행방 홈')
  })

  it('메뉴 여섯 줄을 정한 차례로 보인다', async () => {
    const w = await open()
    expect(
      w
        .get('main')
        .findAll('a')
        .map((a) => a.text()),
    ).toEqual(['내 계정', '내 여행', '방 설정', '멤버 관리', '서비스 안내BETA', '의견 보내기'])
  })

  it.each([
    ['내 계정', 'my-account', '내 계정'],
    ['내 여행', 'my-trips', '내 여행'],
    ['방 설정', 'trip-info', '방 정보'],
    ['멤버 관리', 'member-manage', '멤버 관리'],
  ])("'%s'에서 뒤로 가면 메뉴로 돌아온다", async (row, name, title) => {
    const w = await open()
    await link(w, row).trigger('click')
    await arrive(name, title)
    await w.get('a[aria-label="뒤로"]').trigger('click')
    await arrive('trip-menu', '메뉴')
    expect(router.currentRoute.value.fullPath).toBe(`${HOME}/menu`)
  })

  it.each(['/manage', '/manage/host', '/manage/guide'])(
    '없앤 관리 주소 %s를 열면 메뉴로 간다',
    async (old) => {
      const w = await open(HOME + old)
      expect(router.currentRoute.value.fullPath).toBe(`${HOME}/menu`)
      expect(w.get('h1').text()).toBe('메뉴')
    },
  )
})

describe('메뉴의 포커스', () => {
  it.each([
    ['내 계정', 'my-account', '내 계정'],
    ['내 여행', 'my-trips', '내 여행'],
    ['방 설정', 'trip-info', '방 정보'],
    ['멤버 관리', 'member-manage', '멤버 관리'],
  ])("'%s'에서 브라우저 뒤로 돌아오면 누른 줄로 포커스가 온다", async (row, name, title) => {
    const w = await open(undefined, createWebHistory())
    await link(w, row).trigger('click')
    await arrive(name, title)
    router.back()
    await arrive('trip-menu', '메뉴')
    await vi.waitFor(() => expect(document.activeElement?.textContent?.trim()).toBe(row))
  })
})

describe('방 정보', () => {
  it.each([true, false])(
    '여행명, 국내·국제, 일정을 보이고 멤버는 보이지 않는다 (방장 %s)',
    async (isHost) => {
      tripResponds((home) => {
        home.me = { memberId: isHost ? 1 : 2, isHost }
        Object.assign(home.trip, {
          route: 'INTERNATIONAL',
          startDate: '2026-12-03',
          endDate: '2026-12-06',
        })
      })
      const w = await open(`${HOME}/menu/info`)
      const main = w.get('main')
      expect(main.get('h2').text()).toBe('도쿄 여행')
      expect(main.text()).toContain('국제')
      expect(main.text()).toContain('12월 3일 – 12월 6일 · 3박 4일')
      expect(main.text()).not.toContain('시온')
      expect(main.text()).not.toContain('방장')
    },
  )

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

describe.each(['/menu', '/menu/info'])('%s의 여행방 접근', (path) => {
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
