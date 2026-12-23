import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createWebHistory, type RouterHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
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

const dialog = () => wrapper!.find('[role="dialog"]')
const asRole = (isHost: boolean) =>
  tripResponds((home) => {
    home.me = { memberId: isHost ? 1 : 2, isHost }
  })

describe('여행방 메뉴 시트', () => {
  it("홈의 '메뉴'로 홈 위에 열고 방 설정 한 줄만 보인다", async () => {
    const w = await open(HOME)
    await link(w, '메뉴').trigger('click')
    await vi.waitFor(() => expect(dialog().exists()).toBe(true))
    expect(router.currentRoute.value.fullPath).toBe(`${HOME}/menu`)
    expect(w.get('h1').text()).toBe('여행방 홈')
    expect(
      dialog()
        .findAll('a, button')
        .map((e) => e.text()),
    ).toEqual(['방 설정', '취소'])
    expect(document.activeElement?.textContent?.trim()).toBe('방 설정')
    // 뒤의 홈과 아래 탭은 막는다. 탭은 여행방에 머문다.
    expect(w.get('main').attributes('inert')).toBe('true')
    const nav = w.get('nav[aria-label="여행방 메뉴"]')
    expect(nav.attributes('inert')).toBeDefined()
    expect(nav.get('[aria-current="page"]').text()).toBe('여행방')
  })

  it.each(['취소', 'Esc'])("'%s'로 닫으면 홈으로 돌아가 '메뉴'로 포커스가 온다", async (how) => {
    const w = await open(HOME, createWebHistory())
    await link(w, '메뉴').trigger('click')
    await vi.waitFor(() => expect(dialog().exists()).toBe(true))
    if (how === 'Esc') await dialog().trigger('keydown', { key: 'Escape' })
    else await dialog().get('button').trigger('click')
    await vi.waitFor(() => expect(dialog().exists()).toBe(false))
    expect(router.currentRoute.value.fullPath).toBe(HOME)
    expect(w.get('main').attributes('inert')).not.toBe('true')
    await vi.waitFor(() => expect(document.activeElement?.textContent?.trim()).toBe('메뉴'))
  })

  it('취소를 잇달아 눌러도 한 번만 뒤로 간다', async () => {
    const w = await open(HOME, createWebHistory())
    await link(w, '메뉴').trigger('click')
    await vi.waitFor(() => expect(dialog().exists()).toBe(true))
    const go = vi.spyOn(window.history, 'go')
    const cancel = dialog().get('button')
    await Promise.all([cancel.trigger('click'), cancel.trigger('click')])
    await vi.waitFor(() => expect(dialog().exists()).toBe(false))
    expect(go).toHaveBeenCalledTimes(1)
    go.mockRestore()
  })

  it('메뉴 주소를 바로 열었어도 닫으면 홈이 남는다', async () => {
    await open()
    await dialog().get('button').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(HOME))
  })

  it('홈을 불러오기 전에 닫으면 화면 제목으로 포커스를 옮긴다', async () => {
    server.use(http.get('*/api/trips/:tripId', () => delay('infinite')))
    await open()
    await dialog().get('button').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(HOME))
    await vi.waitFor(() => expect(document.activeElement?.textContent).toBe('여행방 홈'))
  })

  it('방 설정에서 브라우저 뒤로 가면 시트가 아니라 홈으로 돌아온다', async () => {
    const w = await open(HOME, createWebHistory())
    await link(w, '메뉴').trigger('click')
    await vi.waitFor(() => expect(dialog().exists()).toBe(true))
    await link(w, '방 설정').trigger('click')
    await arrive('trip-info', '방 정보')
    router.back()
    await arrive('trip-home', '여행방 홈')
    expect(dialog().exists()).toBe(false)
    await vi.waitFor(() => expect(document.activeElement?.textContent?.trim()).toBe('메뉴'))
  })

  it.each(['/manage', '/manage/host', '/manage/guide'])(
    '없앤 관리 주소 %s를 열면 메뉴로 간다',
    async (old) => {
      await open(HOME + old)
      expect(router.currentRoute.value.fullPath).toBe(`${HOME}/menu`)
      expect(dialog().text()).toContain('방 설정')
    },
  )
})

describe('멤버 관리로 가는 길', () => {
  it.each([
    ['방장', true],
    ['멤버', false],
  ])('%s도 홈 → 메뉴 → 방 설정 → 멤버 관리에서 방 나가기까지 닿는다', async (_role, isHost) => {
    asRole(isHost)
    const w = await open(HOME)
    await link(w, '메뉴').trigger('click')
    await vi.waitFor(() => expect(dialog().exists()).toBe(true))
    await link(w, '방 설정').trigger('click')
    await arrive('trip-info', '방 정보')
    await vi.waitFor(() => expect(link(w, '멤버 관리')).toBeDefined())
    await link(w, '멤버 관리').trigger('click')
    await arrive('member-manage', '멤버 관리')
    await vi.waitFor(() => expect(w.get('main').text()).toContain('방 나가기'))
    // 방장 전용 줄은 그대로 방장에게만 보인다.
    expect(w.get('main').text().includes('방장 넘기기')).toBe(isHost)
    await w.get('a[aria-label="뒤로"]').trigger('click')
    await arrive('trip-info', '방 정보')
    await w.get('a[aria-label="뒤로"]').trigger('click')
    await arrive('trip-home', '여행방 홈')
  })

  it('멤버 관리에서 브라우저 뒤로 돌아오면 누른 줄로 포커스가 온다', async () => {
    const w = await open(`${HOME}/menu/info`, createWebHistory())
    await link(w, '멤버 관리').trigger('click')
    await arrive('member-manage', '멤버 관리')
    router.back()
    await arrive('trip-info', '방 정보')
    await vi.waitFor(() => expect(document.activeElement?.textContent?.trim()).toBe('멤버 관리'))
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
