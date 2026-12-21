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
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

type CheckItemRequest = components['schemas']['CheckItemRequest']
type ErrorResponse = components['schemas']['ErrorResponse']
type ItemConflictResponse = components['schemas']['ItemConflictResponse']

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

function checkFails(status: number, body: ErrorResponse | ItemConflictResponse) {
  server.use(
    http.post('*/api/trips/:tripId/items/:itemId/check', () => HttpResponse.json(body, { status })),
  )
}

/** 다른 멤버(memberId 2)가 가져가기로 한 멀티탭. */
function takenByOther() {
  const item = mockTripHome('tokyoTrip_42').sharedItems[0]!
  return { ...item, assigneeMemberId: 2, version: item.version + 1 }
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
    const gets = countGets('*/api/trips/:tripId', mockTripHome('tokyoTrip_42'))
    const w = await open('/trips/tokyoTrip_42')

    await box(w, '멀티탭').setValue(true)
    await vi.waitFor(() => expect(gets.count).toBe(2))
    expect(bodies).toEqual([{ checked: true, version: 0 }])
  })

  it('내가 가져가는 짐은 체크 상자가 있고, 다른 멤버가 가져가는 짐은 없다', async () => {
    const w = await open('/trips/tokyoTrip_42')
    expect(box(w, '110V 어댑터').exists()).toBe(true)
    expect(box(w, '헤어드라이어').exists()).toBe(false)
  })

  it('미정인 공용 짐을 체크하면 응답 전에도 가져갈 사람이 나로 보인다', async () => {
    captureCheck(new Promise(() => {}))
    const w = await open('/trips/tokyoTrip_42')
    // 챙긴 짐은 접혀 있어 펼쳐 둔다.
    await w.get('button[aria-expanded="false"]').trigger('click')

    await box(w, '멀티탭').setValue(true)
    await flushPromises()
    expect(w.find('[aria-label="멀티탭 가져갈 사람 바꾸기, 지금 나"]').exists()).toBe(true)
  })

  it('체크하다 실패하면 토스트를 띄우고 상자와 머리글 챙김 수를 되돌린다', async () => {
    checkFails(500, { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' })
    const w = await open('/trips/tokyoTrip_42')

    await box(w, '멀티탭').setValue(true)
    await vi.waitFor(() =>
      expect(w.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.'),
    )
    await flushPromises()
    expect(w.text()).toContain('3/8 챙김')
    expect(box(w, '멀티탭').element.checked).toBe(false)
    expect(w.find('[aria-label="멀티탭 가져갈 사람 정하기, 아직 미정"]').exists()).toBe(true)
  })

  it('체크하면 머리글 챙김 수가 바로 는다', async () => {
    captureCheck(new Promise(() => {}))
    const w = await open('/trips/tokyoTrip_42')
    expect(w.text()).toContain('3/8 챙김')

    await box(w, '멀티탭').setValue(true)
    await flushPromises()
    expect(w.text()).toContain('4/8 챙김')
  })

  it('체크한 줄이 접힌 챙긴 짐으로 들어가면 챙긴 짐 버튼에 포커스를 둔다', async () => {
    captureCheck(new Promise(() => {}))
    const w = await open('/trips/tokyoTrip_42')

    box(w, '멀티탭').element.focus()
    await box(w, '멀티탭').setValue(true)
    await flushPromises()
    expect(document.activeElement?.textContent).toContain('챙긴 짐')
  })

  it('체크 요청 중에 온 5초 새로고침이 누른 상자, 챙김 수, 가져갈 사람을 되돌리지 않는다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    captureCheck(new Promise(() => {}))
    const gets = countGets('*/api/trips/:tripId', mockTripHome('tokyoTrip_42'))
    const w = await open('/trips/tokyoTrip_42')
    await w.get('button[aria-expanded="false"]').trigger('click')

    await box(w, '멀티탭').setValue(true)
    vi.advanceTimersByTime(5000) // 새로고침 응답은 아직 체크 전 값이다
    await vi.waitFor(() => expect(gets.count).toBe(2))
    await flushPromises()
    expect(box(w, '멀티탭').element.checked).toBe(true)
    expect(w.text()).toContain('4/8 챙김')
    expect(w.find('[aria-label="멀티탭 가져갈 사람 바꾸기, 지금 나"]').exists()).toBe(true)
  })

  it('체크하다 로그인이 풀렸으면(401) 로그인으로 간다', async () => {
    checkFails(401, { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' })
    vi.mocked(goToLogin).mockClear()
    const w = await open('/trips/tokyoTrip_42')

    await box(w, '멀티탭').setValue(true)
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42'))
  })

  it.each([
    [
      'NT76 다른 멤버가 먼저 가져갔으면(409)',
      409,
      {
        code: 'SHARED_ITEM_ASSIGNEE_CONFLICT',
        message: '하람 님이 먼저 가져가기로 했어요.',
        latest: takenByOther(),
      } satisfies ItemConflictResponse,
    ],
    [
      '가져가는 사람이 아니면(403)',
      403,
      { code: 'FORBIDDEN', message: '가져가는 사람만 체크할 수 있어요.' } satisfies ErrorResponse,
    ],
    [
      '짐이 지워졌으면(404)',
      404,
      { code: 'ITEM_NOT_FOUND', message: '짐을 찾을 수 없어요.' } satisfies ErrorResponse,
    ],
  ] as const)(
    '%s 토스트를 띄우고 홈을 다시 불러 그 줄의 상자를 없앤다',
    async (_name, status, body) => {
      checkFails(status, body)
      const latest = mockTripHome('tokyoTrip_42')
      if (status === 404) latest.sharedItems.shift()
      else latest.sharedItems[0] = takenByOther()
      const gets = countGets('*/api/trips/:tripId', mockTripHome('tokyoTrip_42'), latest)
      const w = await open('/trips/tokyoTrip_42')

      await box(w, '멀티탭').setValue(true)
      await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(body.message))
      await vi.waitFor(() => expect(gets.count).toBe(2))
      await flushPromises()
      expect(box(w, '멀티탭').exists()).toBe(false)
    },
  )
})
