import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function homeFails(status: number, code: string, message: string) {
  server.use(
    http.get('*/api/trips/:tripId', () => HttpResponse.json({ code, message }, { status })),
  )
}

describe('여행방 홈', () => {
  it('여행 이름, 날짜와 인원, D-day를 보여 준다', async () => {
    const { wrapper } = await open('/trips/42')
    const hero = wrapper.text()
    expect(hero).toContain('도쿄 여행')
    expect(hero).toContain('12월 3일 – 6일 · 4명')
    expect(hero).toContain('D-3')
  })

  it('불러오는 동안은 내용 없이 아래 탭만 보인다', async () => {
    server.use(
      http.get('*/api/trips/:tripId', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open('/trips/42')
    expect(wrapper.text()).not.toContain('도쿄 여행')
    expect(wrapper.get('nav').text()).toContain('여행방')
  })

  it('멤버가 아닌 여행방이면 토스트를 띄우고 사이트 입구로 보낸다', async () => {
    homeFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open('/trips/42')
    expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    // 사이트 입구가 GET /me로 보낼 곳을 고른다
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
  })

  it('로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    homeFails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    await open('/trips/42')
    expect(goToLogin).toHaveBeenCalledWith('/trips/42')
  })

  it('그 밖의 오류는 서버 문구를 토스트로 띄운다', async () => {
    homeFails(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.')
    const { wrapper, router } = await open('/trips/42')
    expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/42')
  })
})
