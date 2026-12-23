import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { watch } from 'vue'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { deferred } from '@/__tests__/deferred'
import { mockCarriagePreview, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'
import { useToastStore } from '@/stores/useToastStore'

type Schemas = components['schemas']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

const SCREENS = [
  { screen: '공용 짐', path: 'shared-items/new', label: '무엇을 가져가나요?', add: '공용 짐 추가' },
  { screen: '내 짐', path: 'my-items/new', label: '무엇을 챙기나요?', add: '추가' },
]
const fails = (status: number, code: Schemas['ErrorCode'], message: string, latest?: unknown) =>
  HttpResponse.json({ code, message, latest }, { status })
const FAILED = "'전기포트'를 추가하지 못했어요. 다시 추가해 주세요."
const UNKNOWN = "'전기포트' 추가 결과를 확인하지 못했어요. 짐 목록을 확인해 주세요."

/**
 * 이름을 넣고 추가를 누른 뒤, 응답 전에 이름을 고치고 `to`로 떠난다. 그다음 응답을 받는다.
 * `returning`이면 응답 전에 같은 추가 화면으로 돌아와 새 이름을 적는다.
 */
async function leaveWhileAdding(
  { path, label, add }: (typeof SCREENS)[number],
  to: string,
  response: () => Response,
  returning = false,
) {
  const requested = deferred()
  const respond = deferred()
  server.use(
    http.post('*/api/trips/:tripId/items', async () => {
      requested.resolve()
      await respond.promise
      return response()
    }),
  )
  const router = createAppRouter(createMemoryHistory())
  const pinia = createPinia()
  const w = mount(App, { global: { plugins: [pinia, router] }, attachTo: document.body })
  wrapper = w
  const toasts: string[] = []
  const store = useToastStore(pinia)
  watch(
    () => store.message,
    (message) => message && toasts.push(message),
    { flush: 'sync' },
  )
  await router.push(`/trips/tokyoTrip_42/${path}`)
  await flushPromises()
  const nameField = () => {
    const id = w
      .findAll('label')
      .find((l) => l.text() === label)!
      .attributes('for')
    return w.get<HTMLInputElement>(`[id="${id}"]`)
  }
  const name = nameField()
  await name.setValue(' 전기포트 ')
  // 내 짐은 이름을 분석하는 동안 추가를 기다린다.
  await vi.waitFor(async () => {
    const button = w.findAll('button').find((b) => b.text() === add)!
    expect(button.attributes('disabled')).toBeUndefined()
    await button.trigger('click')
  })
  await requested.promise
  await name.setValue('우산')
  await router.push(to)
  await flushPromises()
  if (returning) {
    await router.push(`/trips/tokyoTrip_42/${path}`)
    await flushPromises()
    await nameField().setValue('충전기')
  }
  respond.resolve()
  // 응답을 읽고 화면을 옮길 만큼 기다린다.
  await new Promise((resolve) => setTimeout(resolve, 50))
  await flushPromises()
  return { router, w, toasts, nameField }
}

const CASES = [
  {
    why: '반입 금지(409)',
    text: FAILED,
    response: () =>
      fails(
        409,
        'CARRIAGE_PROHIBITED',
        '비행기에 실을 수 없는 짐이에요.',
        mockCarriagePreview('폭죽').carriage,
      ),
  },
  {
    why: '없는 여행방(404)',
    text: FAILED,
    response: () => fails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.'),
  },
  {
    why: '서버 오류(500)',
    text: FAILED,
    response: () => fails(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.'),
  },
  { why: '연결 끊김', text: UNKNOWN, response: () => HttpResponse.error() },
  {
    why: '중간 서버의 시간 초과(504)',
    text: UNKNOWN,
    response: () => new HttpResponse('<html>504</html>', { status: 504 }),
  },
]

describe.each(SCREENS)('$screen을 추가하는 동안 떠난 뒤 실패', (screen) => {
  const places = [
    '/trips',
    '/trips/tokyoTrip_42/expenses',
    '/trips/osakaTrip_42',
    `/trips/osakaTrip_42/${screen.path}`,
  ]

  it.each(CASES.flatMap((c) => places.map((to) => ({ ...c, to }))))(
    '$why이면 $to에 머무르고 보낸 이름으로 한 번 알린다',
    async ({ to, response, text }) => {
      const { router, w, toasts } = await leaveWhileAdding(screen, to, response)
      expect(toasts).toEqual([text])
      expect(router.currentRoute.value.fullPath).toBe(to)
      expect(w.text()).not.toContain('등록할 수 없어요')
    },
  )

  it('로그인이 끊겼으면(401) 지금 보는 화면으로 돌아오게 로그인으로 보낸다', async () => {
    const { toasts } = await leaveWhileAdding(screen, '/trips/osakaTrip_42', () =>
      fails(401, 'UNAUTHENTICATED', '로그인이 필요해요.'),
    )
    expect(goToLogin).toHaveBeenCalledExactlyOnceWith('/trips/osakaTrip_42')
    expect(toasts).toEqual([])
  })
})

describe.each(SCREENS)('$screen을 추가하는 동안 떠났다가 같은 추가 화면으로 돌아오면', (screen) => {
  const back = `/trips/tokyoTrip_42/${screen.path}`
  // 다른 방의 같은 화면을 거치면 컴포넌트가 다시 쓰인다.
  const vias = ['/trips/tokyoTrip_42', `/trips/osakaTrip_42/${screen.path}`]
  const added = {
    why: '성공',
    text: null,
    response: () =>
      HttpResponse.json(
        { ...mockTripHome('tokyoTrip_42').sharedItems[0]!, findings: [] },
        { status: 201 },
      ),
  }

  it.each([added, ...CASES].flatMap((c) => vias.map((via) => ({ ...c, via }))))(
    '$via에서 돌아온 뒤 앞 추가가 $why이어도 적던 화면에 머무른다',
    async ({ via, response, text }) => {
      const { router, w, toasts, nameField } = await leaveWhileAdding(screen, via, response, true)
      expect(toasts).toEqual(text ? [text] : [])
      expect(router.currentRoute.value.fullPath).toBe(back)
      expect(nameField().element.value).toBe('충전기')
      expect(w.text()).not.toContain('등록할 수 없어요')
    },
  )
})
