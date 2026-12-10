import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

type ErrorCode = components['schemas']['ErrorCode']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

async function open(path = '/trips/42/my-items') {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function myItemsAre(body: ReturnType<typeof mockMyItems>) {
  server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(body)))
}

function myItemsFail(status: number, code: ErrorCode, message: string) {
  server.use(
    http.get('*/api/trips/:tripId/me/items', () =>
      HttpResponse.json({ code, message } satisfies ErrorResponse, { status }),
    ),
  )
}

/** 이름으로 짐 줄을 찾는다. */
function row(w: VueWrapper, name: string) {
  return w.findAll('li').find((li) => li.text().includes(name))
}

describe('내 짐 · 종류별', () => {
  it('짐 수와 공용·필수·개인 묶음을 차례로 보여 준다', async () => {
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('짐 9개')
    expect(wrapper.findAll('h2').map((h) => h.text())).toEqual(['공용 2개', '필수 3개', '개인 4개'])
  })

  it('짐 줄 보조 글씨에 위치와 무게를 보여 준다', async () => {
    const { wrapper } = await open()
    expect(row(wrapper, '110V 어댑터')!.text()).toContain('기내 · 0.1 kg')
    expect(row(wrapper, '여권')!.text()).toContain('몸에 지님 · 예상 0.1 kg')
    expect(row(wrapper, '옷')!.text()).toContain('위탁 · 예상 2 kg')
  })

  it('무게를 모르는 짐은 위치만 보여 준다', async () => {
    const body = mockMyItems()
    body.items[3]!.item.weightG = null
    myItemsAre(body)
    const { wrapper } = await open()
    const text = row(wrapper, '상비약')!.text()
    expect(text).toContain('위탁')
    expect(text).not.toContain('kg')
  })

  it('위치를 아직 고르지 않은 위험 품목은 무게만 보여 준다', async () => {
    const body = mockMyItems()
    body.items[5]!.item.location = null
    myItemsAre(body)
    const { wrapper } = await open()
    const sub = row(wrapper, '보조배터리 10000mAh')!
      .findAll('span')
      .map((s) => s.text())
    expect(sub).toContain('예상 0.2 kg')
  })

  it('챙겼는지를 글자로 알린다', async () => {
    const { wrapper } = await open()
    expect(row(wrapper, '여권')!.text()).toContain('챙김')
    expect(row(wrapper, '여권')!.text()).not.toContain('아직 안 챙김')
    expect(row(wrapper, '상비약')!.text()).toContain('아직 안 챙김')
  })

  it('짐이 없는 묶음은 보여 주지 않는다', async () => {
    const body = mockMyItems()
    body.items = body.items.filter(({ item }) => item.category !== 'PERSONAL')
    myItemsAre(body)
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('짐 5개')
    expect(wrapper.findAll('h2').map((h) => h.text())).toEqual(['공용 2개', '필수 3개'])
  })

  it('불러오는 동안은 내용 없이 아래 탭만 보인다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/items', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    expect(wrapper.text()).not.toContain('짐 9개')
    expect(wrapper.find('h2').exists()).toBe(false)
    expect(wrapper.get('nav').text()).toContain('내 짐')
  })

  it('NT08 멤버가 아닌 여행방이면 토스트를 띄우고 사이트 입구로 보낸다', async () => {
    myItemsFail(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
  })

  it('NT08 로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    myItemsFail(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    await open()
    expect(goToLogin).toHaveBeenCalledWith('/trips/42/my-items')
  })

  it('그 밖의 오류는 서버 문구를 토스트로 띄운다', async () => {
    myItemsFail(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.')
    const { router, wrapper } = await open()
    expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/42/my-items')
  })
})
