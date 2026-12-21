import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type TripHome = components['schemas']['TripHomeResponse']

/** 방과 보는 멤버(시온, 1)마다 따로 기억한다. */
const KEY = 'naneozim:lastHost:tokyoTrip_42:1'

let wrapper: VueWrapper | undefined
beforeEach(() => localStorage.clear())
afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
  vi.useRealTimers()
})

async function open() {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] } })
  await router.push('/trips/tokyoTrip_42')
  await router.isReady()
  await flushPromises()
  return wrapper
}

/** 하람(2)이 방장인 홈. 보는 사람은 그대로 시온(1)이다. */
function haramIsHost() {
  const home: TripHome = mockTripHome('tokyoTrip_42')
  home.me = { memberId: 1, isHost: false }
  home.members = home.members.map((m) => ({ ...m, isHost: m.memberId === 2 }))
  return home
}

function cardTitle(w: VueWrapper, name: string) {
  return w.findAll('h3').find((h) => h.text().startsWith(name))!
}

describe('여행방 홈 · 새 방장', () => {
  it('처음 연 방은 방장을 기억만 하고 새 방장을 달지 않는다', async () => {
    const w = await open()
    expect(w.text()).not.toContain('새 방장')
    expect(localStorage.getItem(KEY)).toBe('1')
  })

  it('기억한 방장과 다르면 그 방장 카드에 새 방장을 단다', async () => {
    localStorage.setItem(KEY, '1')
    server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(haramIsHost())))
    const w = await open()
    expect(cardTitle(w, '하람').text()).toContain('새 방장')
    expect(cardTitle(w, '시온').text()).not.toContain('새 방장')
    expect(localStorage.getItem(KEY)).toBe('2')
  })

  it('한 번 본 새 방장은 다음에 열 때 달지 않는다', async () => {
    localStorage.setItem(KEY, '1')
    server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(haramIsHost())))
    ;(await open()).unmount()
    wrapper = undefined
    const w = await open()
    expect(w.text()).not.toContain('새 방장')
  })

  it('보는 동안 방장이 바뀌면 다시 불러온 뒤 새 방장을 달고, 5초 뒤에도 그대로 둔다', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    let calls = 0
    server.use(
      http.get('*/api/trips/:tripId', () => {
        calls += 1
        return HttpResponse.json(calls === 1 ? mockTripHome('tokyoTrip_42') : haramIsHost())
      }),
    )
    const w = await open()
    expect(w.text()).not.toContain('새 방장')
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(cardTitle(w, '하람').text()).toContain('새 방장')
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(cardTitle(w, '하람').text()).toContain('새 방장')
  })

  it('브라우저 저장소를 쓸 수 없어도 홈을 그린다', async () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('blocked')
    })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('blocked')
    })
    const w = await open()
    expect(w.text()).toContain('멤버별 준비')
    expect(w.text()).not.toContain('새 방장')
  })

  it('같은 브라우저라도 다른 멤버가 기억한 방장으로는 새 방장을 달지 않는다', async () => {
    localStorage.setItem('naneozim:lastHost:tokyoTrip_42:9', '2')
    const w = await open()
    expect(w.text()).not.toContain('새 방장')
    expect(localStorage.getItem(KEY)).toBe('1')
  })

  it('공개 ID 전의 숫자 방 키가 남아 있어도 읽지 않고, 처음 연 방처럼 기억만 한다', async () => {
    localStorage.setItem('naneozim:lastHost:42:1', '2')
    server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(haramIsHost())))
    const w = await open()
    expect(w.text()).not.toContain('새 방장')
    expect(localStorage.getItem(KEY)).toBe('2')
  })
})
