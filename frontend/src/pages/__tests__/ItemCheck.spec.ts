import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { deferred } from '@/__tests__/deferred'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockMyItems } from '@/mocks/handlers'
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

describe('내 짐 체크', () => {
  it('NT35 개인 짐을 체크하면 챙긴 짐이 바로 6개가 되고 checked만 보낸다', async () => {
    const bodies = captureCheck()
    const w = await open('/trips/tokyoTrip_42/my-items')
    expect(box(w, '보조배터리 10000mAh').element.checked).toBe(false)

    await box(w, '보조배터리 10000mAh').setValue(true)
    expect(box(w, '보조배터리 10000mAh').element.checked).toBe(true)
    expect(w.text()).toContain('9개 중 6개 챙김')
    expect(w.get('[aria-label="챙긴 짐"]').attributes('aria-valuenow')).toBe('66')
    await flushPromises()
    expect(bodies).toEqual([{ checked: true }])
  })

  it.each([
    ['필수 짐을 해제하면 checked: false만', '여권', false, { checked: false }],
    [
      '공용 짐을 체크하면 받아 둔 version을 함께',
      '110V 어댑터',
      true,
      { checked: true, version: 0 },
    ],
  ])('%s 보낸다', async (_, name, value, body) => {
    const bodies = captureCheck()
    const w = await open('/trips/tokyoTrip_42/my-items')
    await box(w, name).setValue(value)
    await flushPromises()
    expect(bodies).toEqual([body])
  })

  it('체크가 저장되면 내 짐을 다시 불러 서버 값으로 맞춘다', async () => {
    captureCheck()
    const saved = mockMyItems()
    saved.items[5]!.item.checked = true
    const gets = countGets('*/api/trips/:tripId/me/items', mockMyItems(), saved)
    const w = await open('/trips/tokyoTrip_42/my-items')

    await box(w, '보조배터리 10000mAh').setValue(true)
    await vi.waitFor(() => expect(gets.count).toBe(2))
    await flushPromises()
    expect(box(w, '보조배터리 10000mAh').element.checked).toBe(true)
  })

  it('체크하다 실패하면 토스트를 띄우고 상자와 진행률을 되돌린다', async () => {
    checkFails(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.')
    const w = await open('/trips/tokyoTrip_42/my-items')
    await box(w, '보조배터리 10000mAh').setValue(true)
    await vi.waitFor(() =>
      expect(w.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.'),
    )
    expect(box(w, '보조배터리 10000mAh').element.checked).toBe(false)
    expect(w.text()).toContain('9개 중 5개 챙김')
  })

  it.each([
    [409, 'SHARED_ITEM_ASSIGNEE_CONFLICT', '하람 님이 먼저 가져가기로 했어요.'],
    [404, 'ITEM_NOT_FOUND', '짐을 찾을 수 없어요.'],
  ] as const)('%s %s이면 토스트를 띄우고 최신 내 짐으로 바꾼다', async (status, code, message) => {
    checkFails(status, code, message)
    const latest = mockMyItems()
    latest.items = latest.items.filter(({ item }) => item.name !== '110V 어댑터')
    countGets('*/api/trips/:tripId/me/items', mockMyItems(), latest)
    const w = await open('/trips/tokyoTrip_42/my-items')

    await box(w, '110V 어댑터').setValue(true)
    await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(message))
    await vi.waitFor(() => expect(box(w, '110V 어댑터').exists()).toBe(false))
  })

  it('체크 뒤 다시 불러오는 동안에는 5초 새로고침을 보내지 않아 상자가 되돌아가지 않는다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    captureCheck()
    const release = deferred()
    const saved = mockMyItems()
    saved.items[5]!.item.checked = true
    const gets = { count: 0 }
    server.use(
      http.get('*/api/trips/:tripId/me/items', async () => {
        const n = gets.count++
        if (n === 1) await release.promise // 체크 뒤 다시 부르기
        return HttpResponse.json(n === 0 ? mockMyItems() : saved)
      }),
    )
    const w = await open('/trips/tokyoTrip_42/my-items')

    await box(w, '보조배터리 10000mAh').setValue(true)
    await vi.waitFor(() => expect(gets.count).toBe(2))
    vi.advanceTimersByTime(5000)
    await flushPromises()
    expect(gets.count).toBe(2)
    release.resolve()
    await flushPromises()
    expect(box(w, '보조배터리 10000mAh').element.checked).toBe(true)
  })

  it('체크 요청 중에 온 5초 새로고침이 누른 상자를 되돌리지 않는다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    const release = deferred()
    captureCheck(release.promise)
    const w = await open('/trips/tokyoTrip_42/my-items')

    await box(w, '보조배터리 10000mAh').setValue(true)
    vi.advanceTimersByTime(5000) // 새로고침 응답은 아직 체크 전 값이다
    await flushPromises()
    expect(box(w, '보조배터리 10000mAh').element.checked).toBe(true)
    release.resolve()
    await flushPromises()
  })

  it('요청 중에 같은 상자를 다시 눌러도 한 번만 보내고 상자는 누른 값 그대로다', async () => {
    const release = deferred()
    const bodies = captureCheck(release.promise)
    const w = await open('/trips/tokyoTrip_42/my-items')

    await box(w, '보조배터리 10000mAh').setValue(true)
    await box(w, '보조배터리 10000mAh').setValue(false)
    await flushPromises()
    expect(box(w, '보조배터리 10000mAh').element.checked).toBe(true)
    release.resolve()
    await flushPromises()
    expect(bodies).toEqual([{ checked: true }])
  })
})
