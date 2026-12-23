import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createWebHistory, type RouterHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { POLL_INTERVAL_MS } from '@/composables/usePolling'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

const HOME = '/trips/tokyoTrip_42'
const OFFLINE = '인터넷 연결을 확인해 주세요'

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
})

async function open(path: string, history: RouterHistory = createMemoryHistory()) {
  const router = createAppRouter(history)
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await flushPromises()
  return { router, w: wrapper }
}

const disconnect = () => server.use(http.get('*/api/trips/*', () => HttpResponse.error()))
const reconnect = () => server.resetHandlers()
const retry = (w: VueWrapper) => w.findAll('button').find((b) => b.text() === '다시 시도')!

describe('연결이 끊긴 여행방', () => {
  it.each([
    ['홈 화면', '', '도쿄 여행'],
    ['내 짐 화면', '/my-items', '내 가방'],
    ['경비 화면', '/expenses', '여행 금액'],
  ])(
    '%s을 처음 불러오지 못하면 안내하고, 다시 시도하면 같은 화면을 연다',
    async (_n, path, shown) => {
      disconnect()
      const { router, w } = await open(HOME + path)
      await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
      expect(w.text()).toContain('연결되면 이 여행방을 다시 열 수 있어요.')
      expect(w.get('[role="status"]').text()).toBe('')
      expect(w.find('nav[aria-label="여행방 메뉴"]').exists()).toBe(false)
      reconnect()
      await retry(w).trigger('click')
      await vi.waitFor(() => expect(w.text()).toContain(shown))
      expect(w.text()).not.toContain(OFFLINE)
      expect(router.currentRoute.value.fullPath).toBe(HOME + path)
      // 누른 버튼이 사라졌으니 새로 열린 화면으로 포커스를 옮긴다
      expect(document.activeElement).not.toBe(document.body)
    },
  )

  it('다시 시도가 또 실패하면 안내에 남고 토스트로 알린다', async () => {
    disconnect()
    const { w } = await open(HOME)
    await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
    await retry(w).trigger('click')
    await vi.waitFor(() =>
      expect(w.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.'),
    )
    expect(w.text()).toContain(OFFLINE)
  })

  it('기기가 다시 연결되면 누르지 않아도 연다', async () => {
    disconnect()
    const { w } = await open(HOME)
    await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
    reconnect()
    window.dispatchEvent(new Event('online'))
    await vi.waitFor(() => expect(w.text()).toContain('도쿄 여행'))
    expect(document.activeElement).not.toBe(document.body)
  })

  it('앱을 내렸다 돌아오면 누르지 않아도 연다', async () => {
    disconnect()
    const { w } = await open(HOME)
    await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
    reconnect()
    document.dispatchEvent(new Event('visibilitychange'))
    await vi.waitFor(() => expect(w.text()).toContain('도쿄 여행'))
  })

  it('뒤로 가면 앞 화면으로 간다', async () => {
    const { router, w } = await open(`${HOME}/menu/info`, createWebHistory())
    disconnect()
    await router.push(HOME)
    await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
    await w.get('[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(`${HOME}/menu/info`))
  })

  it('앞 화면이 없으면 뒤로가 사이트 입구로 간다', async () => {
    disconnect()
    server.use(
      http.get('*/api/me', () =>
        HttpResponse.json(
          {
            code: 'UNAUTHENTICATED',
            message: '로그인이 필요해요.',
          } satisfies components['schemas']['ErrorResponse'],
          { status: 401 },
        ),
      ),
    )
    const { router, w } = await open(HOME)
    await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
    await w.get('[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/intro'))
  })

  it('서버가 답한 오류는 연결 안내로 바꾸지 않는다', async () => {
    server.use(
      http.get('*/api/trips/:tripId', () =>
        HttpResponse.json(
          {
            code: 'INTERNAL_ERROR',
            message: '잠시 후 다시 시도해 주세요.',
          } satisfies components['schemas']['ErrorResponse'],
          { status: 500 },
        ),
      ),
    )
    const { w } = await open(HOME)
    await vi.waitFor(() =>
      expect(w.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.'),
    )
    expect(w.text()).not.toContain(OFFLINE)
  })

  it('보던 중에 끊기면 보던 내용을 그대로 둔다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    const { w } = await open(HOME)
    await vi.waitFor(() => expect(w.text()).toContain('도쿄 여행'))
    disconnect()
    vi.advanceTimersByTime(POLL_INTERVAL_MS)
    await vi.waitFor(() => expect(w.get('[role="status"]').text()).not.toBe(''))
    expect(w.text()).toContain('도쿄 여행')
    expect(w.text()).not.toContain(OFFLINE)
  })
})
