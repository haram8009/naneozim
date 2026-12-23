import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createWebHistory, type RouterHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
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

async function open(path = `${HOME}/my-info`, history: RouterHistory = createMemoryHistory()) {
  router = createAppRouter(history)
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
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

/** 줄 이름과 가는 화면. 서비스 안내는 머리글이 달라 따로 본다. */
const ROWS = [
  ['내 계정', 'my-account'],
  ['내 여행', 'my-trips'],
] as const

describe('내 정보 (#496, Figma 1471:57708)', () => {
  it('맨 오른쪽 탭으로 열고 그 탭을 현재 화면으로 표시한다', async () => {
    const w = await open(HOME)
    const tab = w.get('nav[aria-label="여행방 메뉴"]').findAll('a')[3]!
    expect(tab.text()).toBe('내 정보')
    await tab.trigger('click')
    await arrive('my-info', '내 정보')
    expect(document.title).toContain('내 정보')
    expect(w.get('nav [aria-current="page"]').text()).toBe('내 정보')
  })

  it('줄을 정한 차례로 보이고, 갈 곳이 없는 자주 챙기는 짐은 숨긴다', async () => {
    const w = await open()
    expect(
      w
        .get('main')
        .findAll('a')
        .map((a) => a.text()),
    ).toEqual(['내 계정', '내 여행', '서비스 안내', '의견 보내기'])
  })

  it.each(ROWS)("'%s'에서 뒤로 가면 내 정보로 돌아온다", async (row, name) => {
    const w = await open()
    await link(w, row).trigger('click')
    await arrive(name, row)
    await w.get('a[aria-label="뒤로"]').trigger('click')
    await arrive('my-info', '내 정보')
    expect(router.currentRoute.value.fullPath).toBe(`${HOME}/my-info`)
  })

  it.each(ROWS)("'%s'에서 브라우저 뒤로 돌아오면 누른 줄로 포커스가 온다", async (row, name) => {
    const w = await open(undefined, createWebHistory())
    await link(w, row).trigger('click')
    await arrive(name, row)
    router.back()
    await arrive('my-info', '내 정보')
    await vi.waitFor(() => expect(document.activeElement?.textContent?.trim()).toBe(row))
  })

  it('로그인이 풀렸으면(401) 이 화면 주소를 들고 로그인으로 보낸다', async () => {
    tripFails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    await open()
    expect(goToLogin).toHaveBeenCalledWith(`${HOME}/my-info`)
  })

  it('보는 동안 내보내졌으면(404) 서버 문구를 띄우고 내 여행으로 간다', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const w = await open()
    tripFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    await vi.advanceTimersByTimeAsync(5000)
    await vi.waitFor(() => {
      expect(w.text()).toContain('여행방을 찾을 수 없어요.')
      expect(router.currentRoute.value.name).toBe('trips')
    })
  })
})
