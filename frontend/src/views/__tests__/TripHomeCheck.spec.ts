import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'

type CheckItemRequest = components['schemas']['CheckItemRequest']
type ErrorResponse = components['schemas']['ErrorResponse']

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
})

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

/** 짐 이름이 이름인 체크 상자. */
function box(w: VueWrapper, name: string) {
  return w.find<HTMLInputElement>(`input[type="checkbox"][aria-label="${name}"]`)
}

/** 체크 요청 본문을 모은다. hold를 주면 그 약속이 풀릴 때까지 응답을 미룬다. */
function captureCheck(hold?: Promise<void>) {
  const bodies: CheckItemRequest[] = []
  server.use(
    http.post('*/api/trips/:tripId/items/:itemId/check', async ({ request }) => {
      bodies.push((await request.json()) as CheckItemRequest)
      await hold
      return HttpResponse.json(mockMyItems().items[5]!.item)
    }),
  )
  return bodies
}

function checkFails(status: number, code: ErrorResponse['code'], message: string) {
  server.use(
    http.post('*/api/trips/:tripId/items/:itemId/check', () =>
      HttpResponse.json({ code, message } satisfies ErrorResponse, { status }),
    ),
  )
}

/** GET 요청 수를 센다. first 다음부터는 next 응답을 준다. */
function countGets(url: string, first: unknown, next = first) {
  const gets = { count: 0 }
  server.use(http.get(url, () => HttpResponse.json((gets.count++ === 0 ? first : next) as object)))
  return gets
}

describe('홈 공용 짐 체크', () => {
  it('아직 미정인 공용 짐을 체크하면 version과 함께 보내고 홈을 다시 부른다', async () => {
    const bodies = captureCheck()
    const gets = countGets('*/api/trips/:tripId', mockTripHome(42))
    const w = await open('/trips/42')

    await box(w, '멀티탭').setValue(true)
    await vi.waitFor(() => expect(gets.count).toBe(2))
    expect(bodies).toEqual([{ checked: true, version: 0 }])
  })

  it('내가 가져가는 짐은 체크 상자가 있고, 다른 멤버가 가져가는 짐은 없다', async () => {
    const w = await open('/trips/42')
    expect(box(w, '110V 어댑터').exists()).toBe(true)
    expect(box(w, '헤어드라이어').exists()).toBe(false)
  })

  it('체크하면 머리글 챙김 수가 바로 늘고, 접힌 챙긴 짐으로 옮겨 간 줄 대신 챙긴 짐 버튼에 포커스를 둔다', async () => {
    captureCheck(new Promise(() => {}))
    const w = await open('/trips/42')
    expect(w.text()).toContain('3/8 챙김')

    box(w, '멀티탭').element.focus()
    await box(w, '멀티탭').setValue(true)
    await flushPromises()
    expect(w.text()).toContain('4/8 챙김')
    expect(document.activeElement?.textContent).toContain('챙긴 짐')
  })

  it.each([
    [409, 'SHARED_ITEM_ASSIGNEE_CONFLICT', '하람 님이 먼저 가져가기로 했어요.'],
    [403, 'FORBIDDEN', '가져가는 사람만 체크할 수 있어요.'],
  ] as const)(
    '%s %s이면 토스트를 띄우고 홈을 다시 불러 최신 담당자로 바꾼다',
    async (status, code, message) => {
      checkFails(status, code, message)
      const latest = mockTripHome(42)
      latest.sharedItems[0]!.assigneeMemberId = 2
      const gets = countGets('*/api/trips/:tripId', mockTripHome(42), latest)
      const w = await open('/trips/42')

      await box(w, '멀티탭').setValue(true)
      await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(message))
      await vi.waitFor(() => expect(gets.count).toBe(2))
      await flushPromises()
      expect(box(w, '멀티탭').exists()).toBe(false)
    },
  )
})
