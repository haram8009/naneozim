import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

type CreateTripResponse = components['schemas']['CreateTripResponse']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

const DRAFT_KEY = 'naneozim:trip-create-draft'
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/
const DRAFT = {
  tripName: '졸업 여행',
  destination: '도쿄',
  route: 'INTERNATIONAL',
  startDate: '2026-12-03',
  endDate: '2026-12-06',
  hostName: '시온',
}

let wrapper: VueWrapper | undefined
let keys: (string | null)[] = []
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2026-12-03T09:00:00+09:00'))
  keys = []
  // 폼을 채우는 대신 로그인하고 돌아온 것처럼 연다
  window.sessionStorage.setItem(DRAFT_KEY, JSON.stringify(DRAFT))
})
afterEach(() => {
  wrapper?.unmount()
  window.sessionStorage.removeItem(DRAFT_KEY)
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

async function open() {
  wrapper?.unmount()
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push('/trips/new')
  await flushPromises()
  return { router, w: wrapper }
}
const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)!
async function press(w: VueWrapper, text: string) {
  await vi.waitFor(() => expect(button(w, text).attributes('disabled')).toBeUndefined())
  await button(w, text).trigger('click')
}
/** 차례대로 답한다. 마지막 답은 되풀이한다. */
function answer(...responses: (() => Response)[]) {
  server.use(
    http.post('*/api/trips', ({ request }) => {
      keys.push(request.headers.get('Idempotency-Key'))
      return responses[Math.min(keys.length, responses.length) - 1]!()
    }),
  )
}
const saved = (status: 200 | 201) => () =>
  HttpResponse.json({ tripId: 'newTrip_0007' } satisfies CreateTripResponse, { status })
const lost = () => HttpResponse.error()
const loggedOut = () =>
  HttpResponse.json(
    { code: 'UNAUTHENTICATED', message: '로그인해 주세요.' } satisfies ErrorResponse,
    { status: 401 },
  )
const sent = (count: number) => vi.waitFor(() => expect(keys).toHaveLength(count))

describe('여행방 만들기를 다시 보낼 때 (#758)', () => {
  it('답을 받지 못해 다시 누르면 같은 키로 보내고, 이미 만든 방이면(200) 그 방으로 간다', async () => {
    answer(lost, saved(200))
    const { router, w } = await open()
    await press(w, '다음')
    await press(w, '선택한 짐으로 설정')
    await sent(1)
    await press(w, '선택한 짐으로 설정')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/trips/newTrip_0007'))
    expect(keys[0]).toMatch(UUID)
    expect(keys).toEqual([keys[0], keys[0]])
  })

  it('답을 받지 못한 뒤 폼으로 돌아가 고쳐도 같은 키로 보낸다', async () => {
    answer(lost, saved(200))
    const { router, w } = await open()
    await press(w, '다음')
    await press(w, '선택한 짐으로 설정')
    await sent(1)
    await vi.waitFor(() =>
      expect(button(w, '선택한 짐으로 설정').attributes('disabled')).toBeUndefined(),
    )
    router.back()
    await vi.waitFor(() => expect(button(w, '다음')).toBeDefined())
    await w.findAll('input[type="text"], input:not([type])')[0]!.setValue('겨울 여행')
    await press(w, '다음')
    await press(w, '선택한 짐으로 설정')
    await sent(2)
    expect(keys[0]).toMatch(UUID)
    expect(keys[1]).toBe(keys[0])
  })

  it('로그인하고 돌아와 이어서 만들 때도 같은 키로 보낸다', async () => {
    answer(lost, loggedOut, saved(200))
    const first = await open()
    await press(first.w, '다음')
    await press(first.w, '선택한 짐으로 설정')
    await sent(1)
    await press(first.w, '선택한 짐으로 설정')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/new'))

    const { w } = await open()
    await press(w, '다음')
    await press(w, '선택한 짐으로 설정')
    await sent(3)
    expect(keys[0]).toMatch(UUID)
    expect(keys).toEqual([keys[0], keys[0], keys[0]])
  })

  it('답을 받지 못하고 떠났다가 다시 열어 다른 여행으로 고치면 새 키를 쓴다', async () => {
    answer(lost, saved(201))
    const first = await open()
    await press(first.w, '다음')
    await press(first.w, '선택한 짐으로 설정')
    await sent(1)

    const { w } = await open()
    await w.findAll('input[type="text"], input:not([type])')[0]!.setValue('겨울 여행')
    await press(w, '다음')
    await press(w, '선택한 짐으로 설정')
    await sent(2)
    expect(keys[1]).toMatch(UUID)
    expect(keys[1]).not.toBe(keys[0])
  })

  it('방을 만든 뒤 새로 시작하면 새 키를 쓴다', async () => {
    answer(saved(201))
    const first = await open()
    await press(first.w, '다음')
    await press(first.w, '선택한 짐으로 설정')
    await vi.waitFor(() => expect(window.sessionStorage.getItem(DRAFT_KEY)).toBeNull())

    window.sessionStorage.setItem(DRAFT_KEY, JSON.stringify(DRAFT))
    const { w } = await open()
    await press(w, '다음')
    await press(w, '선택한 짐으로 설정')
    await sent(2)
    expect(keys[1]).toMatch(UUID)
    expect(keys[1]).not.toBe(keys[0])
  })

  it('임시 저장의 키가 UUID가 아니면 버리고 새로 만든다', async () => {
    window.sessionStorage.setItem(DRAFT_KEY, JSON.stringify({ ...DRAFT, key: 'broken' }))
    answer(saved(201))
    const { w } = await open()
    await press(w, '다음')
    await press(w, '선택한 짐으로 설정')
    await sent(1)
    expect(keys[0]).toMatch(UUID)
  })
})
