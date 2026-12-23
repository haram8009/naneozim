import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import AppToast from '@/components/molecules/app-toast/AppToast.vue'
import { POLL_INTERVAL_MS } from '@/composables/usePolling'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { openPage } from '@/router/openPage'

vi.mock('@/router/openPage', () => ({ openPage: vi.fn<(href: string) => void>() }))
// 화면 파일을 받지 못한 브라우저. WebKit처럼 다시 불러도 계속 실패한다(#730).
vi.mock('@/pages/MyItemsView.vue', () => {
  throw new TypeError('Importing a module script failed.')
})
vi.mock('@/pages/EntryErrorView.vue', () => {
  throw new TypeError('Importing a module script failed.')
})
vi.mock('@/pages/TripInfoView.vue', () => {
  throw new TypeError('Importing a module script failed.')
})

const HOME = '/trips/tokyoTrip_42'
const OFFLINE = '인터넷 연결을 확인해 주세요'
const FAILED = '잠시 후 다시 시도해 주세요.'

let wrapper: VueWrapper | undefined
beforeEach(() => {
  vi.mocked(openPage).mockClear()
  disconnect()
})
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
})

const disconnect = () => server.use(http.head('*/', () => HttpResponse.error()))
const disconnectApi = () => server.use(http.all('*/api/*', () => HttpResponse.error()))
const reconnect = () => server.use(http.head('*/', () => new HttpResponse(null)))

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path).catch(() => undefined)
  await flushPromises()
  return { router, w: wrapper }
}

const tab = (w: VueWrapper) =>
  w.findAll<HTMLElement>('nav[aria-label="여행방 메뉴"] a').find((a) => a.text() === '내 짐')!

/** 여행방 홈에서 끊긴 채 '내 짐'을 눌러 연결 안내를 띄운다. */
async function openOffline() {
  const { router, w } = await open(HOME)
  await vi.waitFor(() => expect(w.text()).toContain('도쿄 여행'))
  disconnectApi()
  tab(w).element.focus()
  await router.push(`${HOME}/my-items`).catch(() => undefined)
  await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
  return { router, w }
}
const retry = (w: VueWrapper) => w.findAll('button').find((b) => b.text() === '다시 시도')!

describe('화면 파일을 받지 못한 이동', () => {
  it('끊긴 채 처음 여는 탭을 누르면 연결을 안내한다', async () => {
    const { w } = await openOffline()
    // 가려진 여행방 홈은 누를 수도 읽을 수도 없다
    expect(tab(w).element.closest('[inert]')).not.toBeNull()
    expect(openPage).not.toHaveBeenCalled()
  })

  it('다시 연결한 뒤 다시 시도하면 누른 탭을 새로 연다', async () => {
    const { w } = await openOffline()
    reconnect()
    await retry(w).trigger('click')
    await vi.waitFor(() => expect(openPage).toHaveBeenCalledWith(`${HOME}/my-items`))
  })

  it('끊긴 채 다시 시도하면 새로 열지 않고 토스트로 알린다', async () => {
    const { w } = await openOffline()
    await retry(w).trigger('click')
    await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(FAILED))
    expect(w.text()).toContain(OFFLINE)
    expect(openPage).not.toHaveBeenCalled()
  })

  it.each([
    ['기기가 다시 연결되면', () => window.dispatchEvent(new Event('online'))],
    ['앱을 내렸다 돌아오면', () => document.dispatchEvent(new Event('visibilitychange'))],
  ])('%s 누르지 않아도 연다', async (_n, back) => {
    await openOffline()
    reconnect()
    back()
    await vi.waitFor(() => expect(openPage).toHaveBeenCalledWith(`${HOME}/my-items`))
  })

  it('뒤로 가면 보던 화면으로 돌아오고, 다시 연결돼도 옮기지 않는다', async () => {
    const { router, w } = await openOffline()
    await w.get('[aria-label="뒤로"]').trigger('click')
    await flushPromises()
    expect(w.text()).not.toContain(OFFLINE)
    expect(w.text()).toContain('도쿄 여행')
    expect(document.activeElement).toBe(tab(w).element)
    expect(tab(w).element.closest('[inert]')).toBeNull()
    expect(router.currentRoute.value.fullPath).toBe(HOME)
    reconnect()
    window.dispatchEvent(new Event('online'))
    await flushPromises()
    expect(openPage).not.toHaveBeenCalled()
  })

  it('안내가 떠 있는 동안 가려진 화면은 새로고침하지 않고, 뒤로 가면 이어 간다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    const { w } = await openOffline()
    vi.advanceTimersByTime(POLL_INTERVAL_MS)
    document.dispatchEvent(new Event('visibilitychange'))
    await new Promise((done) => setTimeout(done, 50))
    expect(w.get('[role="status"]').text()).toBe('')
    await w.get('[aria-label="뒤로"]').trigger('click')
    // 돌아오면 5초를 기다리지 않고 바로 부른다(ADR 0005)
    await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(FAILED))
  })

  it('연결돼 있으면(새로 배포한 뒤 등) 안내 없이 바로 새로 연다', async () => {
    reconnect()
    const { router, w } = await open(HOME)
    await router.push(`${HOME}/my-items`).catch(() => undefined)
    await vi.waitFor(() => expect(openPage).toHaveBeenCalledWith(`${HOME}/my-items`))
    expect(w.text()).not.toContain(OFFLINE)
  })

  it('기다리다 다른 화면으로 옮겼으면 늦게 온 실패로 화면을 바꾸지 않는다', async () => {
    const { router, w } = await open(HOME)
    await router.push(`${HOME}/expenses`)
    await router.push(HOME)
    let fail = () => {}
    router.addRoute({
      path: `${HOME}/slow`,
      meta: { tabBar: true },
      component: () => new Promise((_done, reject) => (fail = () => reject(new TypeError()))),
    })
    const slow = router.push(`${HOME}/slow`).catch(() => undefined)
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(HOME))
    await flushPromises()
    await router.push(`${HOME}/expenses`)
    fail()
    await slow
    await new Promise((done) => setTimeout(done, 50))
    expect(router.currentRoute.value.fullPath).toBe(`${HOME}/expenses`)
    expect(w.text()).not.toContain(OFFLINE)
    expect(openPage).not.toHaveBeenCalled()
  })

  it('기다리다 지금 탭을 다시 눌러 그만두면 늦게 온 실패로 화면을 바꾸지 않는다', async () => {
    const { router, w } = await open(HOME)
    let fail = () => {}
    router.addRoute({
      path: `${HOME}/slow`,
      meta: { tabBar: true },
      component: () => new Promise((_done, reject) => (fail = () => reject(new TypeError()))),
    })
    const slow = router.push(`${HOME}/slow`).catch(() => undefined)
    await flushPromises()
    await router.push(HOME)
    fail()
    await slow
    await new Promise((done) => setTimeout(done, 50))
    expect(w.text()).not.toContain(OFFLINE)
  })

  it('첫 화면부터 받지 못한 안내에서 뒤로 가도 갇히지 않고, 다시 연결되면 연다', async () => {
    disconnectApi()
    const { w } = await open(`${HOME}/my-items`)
    await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
    await w.get('[aria-label="뒤로"]').trigger('click')
    await new Promise((done) => setTimeout(done, 100))
    expect(w.text()).toContain(OFFLINE)
    reconnect()
    window.dispatchEvent(new Event('online'))
    await vi.waitFor(() => expect(openPage).toHaveBeenCalledOnce())
  })

  it('Safari처럼 누른 탭에 포커스가 없었으면 뒤로 온 화면으로 포커스를 옮긴다', async () => {
    const { router, w } = await open(HOME)
    await vi.waitFor(() => expect(w.text()).toContain('도쿄 여행'))
    await router.push(`${HOME}/my-items`).catch(() => undefined)
    await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
    await w.get('[aria-label="뒤로"]').trigger('click')
    await flushPromises()
    expect(document.activeElement).not.toBe(document.body)
    expect(document.activeElement?.contains(tab(w).element)).toBe(true)
  })

  it('첫 화면부터 받지 못하면 연결돼 있어도 저절로 되풀이해 열지 않는다', async () => {
    reconnect()
    const { w } = await open(`${HOME}/my-items`)
    await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
    expect(openPage).not.toHaveBeenCalled()
    // 토스트가 [다시 시도]를 가리지 않게 버튼 위에 띄운다
    expect(w.getComponent(AppToast).props('aboveTabBar')).toBe(true)
  })

  it('아래 탭이 없는 화면은 보던 화면을 두고 토스트로 알리고, 연결된 뒤 누르면 연다', async () => {
    const { router, w } = await open(HOME)
    await vi.waitFor(() => expect(w.text()).toContain('도쿄 여행'))
    await router.push(`${HOME}/menu/info`).catch(() => undefined)
    await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(FAILED))
    expect(w.text()).not.toContain(OFFLINE)
    reconnect()
    await router.push(`${HOME}/menu/info`).catch(() => undefined)
    await vi.waitFor(() => expect(openPage).toHaveBeenCalledWith(`${HOME}/menu/info`))
  })
})
