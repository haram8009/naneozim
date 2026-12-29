import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, type Router } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { createAppRouter } from '@/router'
import {
  mockTripHome,
  mockInitialItems,
  mockItemValidation,
  mockMyItems,
  mockSavedCandidate as candidate,
} from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'
import * as events from '@/utils/betaEvents'

type InitialItemsResponse = components['schemas']['InitialItemsResponse']
type ChooseInitialItemsRequest = components['schemas']['ChooseInitialItemsRequest']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
  vi.mocked(goToLogin).mockClear()
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
})

const RECOMMENDED = mockInitialItems.items.filter((i) => i.recommended)
const DEFAULTS = mockInitialItems.items.filter((i) => !i.recommended)
const idOf = (name: string) => mockInitialItems.items.find((i) => i.name === name)!.catalogItemId

/** GET은 pending이 끝나기 전까지 body를, POST를 받으면 다 고른 것으로 답한다. 부른 횟수와 보낸 본문을 모은다. */
function serve(body: InitialItemsResponse = mockInitialItems) {
  const calls = { get: 0, posts: [] as ChooseInitialItemsRequest[] }
  let chosen = false
  server.use(
    http.get('*/api/trips/:tripId/me/initial-items', () => {
      calls.get += 1
      return HttpResponse.json(chosen ? { pending: false, items: [] } : body)
    }),
    http.post('*/api/trips/:tripId/me/initial-items', async ({ request }) => {
      calls.posts.push((await request.json()) as ChooseInitialItemsRequest)
      chosen = true
      return new HttpResponse(null, { status: 204 })
    }),
  )
  return calls
}

async function mountApp() {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  return { router, w: wrapper }
}

/** 참여하거나 방을 만든 직후처럼 홈으로 간다. */
async function arriveHome(router: Router) {
  await router.push({
    name: 'trip-home',
    params: { tripId: 'tokyoTrip_42' },
    state: { pickInitialItems: true },
  })
  await router.isReady()
  await flushPromises()
}

const sheet = (w: VueWrapper) => w.find('[role="dialog"]')
const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)
const box = (w: VueWrapper, name: string) =>
  sheet(w).get<HTMLInputElement>(`input[type="checkbox"][aria-label="${name}"]`)

async function openSheetAtHome() {
  const calls = serve()
  const { router, w } = await mountApp()
  await arriveHome(router)
  await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
  return { calls, router, w }
}

const initialPath = '*/api/trips/:tripId/me/initial-items'
describe('S28 처음 짐 고르기', () => {
  it.each([['CHECKED' as const], ['CABIN' as const], ['ON_BODY' as const]])(
    'NT68 위치 없는 일반 짐만 서버가 정한 %s로 시작한다',
    async (expected) => {
      const asked: string[] = []
      server.use(
        http.post('*/api/trips/:tripId/item-validations', async ({ request }) => {
          const { rows } = (await request.json()) as components['schemas']['ItemValidationsRequest']
          asked.push(...rows.map(({ name }) => name))
          return HttpResponse.json({
            rows: rows.map((row) => ({ ...mockItemValidation(row), defaultLocation: expected })),
          } satisfies components['schemas']['ItemValidationsResponse'])
        }),
      )
      const candidates = [
        { ...candidate(1), location: null },
        { ...candidate(2), location: 'ON_BODY' as const },
        { ...candidate(3), location: null, carriageCaution: true },
      ]
      const calls = serve({ pending: true, items: [], candidates })
      const { router, w } = await mountApp()
      await arriveHome(router)
      await vi.waitFor(() => expect(button(w, '선택한 짐으로 설정')).toBeDefined())
      await button(w, '선택한 짐으로 설정')!.trigger('click')
      await vi.waitFor(() =>
        expect(calls.posts[0]?.favorites).toMatchObject([
          { favoriteId: 1, location: expected },
          { favoriteId: 2, location: 'ON_BODY' },
          { favoriteId: 3, location: null },
        ]),
      )
      expect(asked).toEqual(['저장 1'])
    },
  )

  it('저장한 짐의 수량·위치와 직접 입력한 용량을 이번 여행에만 적용한다', async () => {
    const battery = { ...candidate(1), name: '보조배터리', carriageCaution: true }
    const calls = serve({ pending: true, items: [], candidates: [battery] })
    const { router, w } = await mountApp()
    await arriveHome(router)
    await vi.waitFor(() => expect(button(w, '수정')).toBeDefined())
    await w.get('[aria-label="보조배터리 수정"]').trigger('click')
    await w.get('[aria-label="하나 늘리기"]').trigger('click')
    await w.get('select').setValue('ON_BODY')
    await button(w, '추가 조건 확인')!.trigger('click')
    await vi.waitFor(() => expect(w.find('input[value="wh"]').exists()).toBe(true))
    await w.get('input[value="wh"]').trigger('change')
    await w.get('input[inputmode="decimal"]').setValue('75')
    await button(w, '반입 조건 확인')!.trigger('click')
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() =>
      expect(calls.posts[0]?.favorites).toMatchObject([
        { favoriteId: 1, quantity: 2, location: 'ON_BODY', conditions: { batteryWh: 75 } },
      ]),
    )
  })
  it('실패한 짐만 다시 고르고 응답이 끊기면 같은 키와 내용으로 재시도한다', async () => {
    const candidates = [candidate(1), candidate(2)]
    serve({ pending: true, items: [], candidates })
    const { router, w } = await mountApp()
    await arriveHome(router)
    await vi.waitFor(() => expect(w.text()).toContain('저장 1'))
    const result = { code: null, findings: null }
    const sent: unknown[] = []
    const keys: (string | null)[] = []
    server.use(
      http.post(initialPath, () =>
        HttpResponse.json({
          rows: [
            {
              ...result,
              clientRowId: '1',
              result: 'CREATED',
              itemId: 31,
              findings: ['INVALID_LOCATION'],
            },
            { ...result, clientRowId: '2', result: 'FAILED', itemId: null },
          ],
        } satisfies components['schemas']['FavoriteCopiesResponse']),
      ),
      http.post('*/api/trips/:tripId/items/batch', async ({ request }) => {
        sent.push(await request.json())
        keys.push(request.headers.get('Idempotency-Key'))
        if (sent.length === 1) return new HttpResponse(null, { status: 408 })
        if (sent.length === 2)
          return HttpResponse.json(
            { code: 'IDEMPOTENCY_KEY_REUSED', message: '다시 확인해 주세요.' },
            { status: 409 },
          )
        return HttpResponse.json({
          rows: [{ ...result, clientRowId: '2', result: 'CREATED', itemId: 32 }],
        })
      }),
    )
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() => expect(button(w, '선택한 짐 추가')).toBeDefined())
    expect(sheet(w).find('input[aria-label="저장 1"]').exists()).toBe(false)
    await box(w, '저장 2').setValue(true)
    await button(w, '선택한 짐 추가')!.trigger('click')
    await vi.waitFor(() => expect(button(w, '다시 시도')).toBeDefined())
    await button(w, '다시 시도')!.trigger('click')
    await vi.waitFor(() => expect(sent).toHaveLength(2))
    expect(sent[0]).toMatchObject({ rows: [{ favoriteId: 2 }] })
    expect(sent[0]).toEqual(sent[1])
    expect(keys[0]).toBeTruthy()
    expect(keys[0]).toBe(keys[1])
    await vi.waitFor(() => expect(box(w, '저장 2').element.checked).toBe(false))
    await box(w, '저장 2').setValue(true)
    await button(w, '선택한 짐 추가')!.trigger('click')
    await vi.waitFor(() => expect(sent).toHaveLength(3))
    expect(keys[2]).not.toBe(keys[1])
    await vi.waitFor(() => expect(button(w, '선택한 짐 추가')).toBeUndefined())
    expect(sheet(w).text()).toContain('위치를 바꿔 주세요')
    expect(sheet(w).find('a[href$="/my-items/31"]').exists()).toBe(true)
  })
  it('홈에서 중복이 제거된 후보 중 처음 여섯 개만 담고 전체보기에서 더 고른다', async () => {
    const saved = Array.from({ length: 7 }, (_, i) => candidate(i + 1))
    const other = { ...candidate(8), favoriteId: null, catalogItemId: 1 }
    const calls = serve({
      ...mockInitialItems,
      candidates: [
        ...saved,
        { ...other, source: 'SUGGESTED', selected: false },
        { ...other, source: 'DEFAULT', name: '기본', catalogItemId: 2 },
      ],
    })
    const { router, w } = await mountApp()
    await arriveHome(router)
    await vi.waitFor(() => expect(w.text()).toContain('저장 1'))
    expect(sheet(w).text()).not.toContain('저장 7')
    expect(sheet(w).text()).not.toContain(RECOMMENDED[0]!.name)
    await button(w, '전체보기')!.trigger('click')
    expect(box(w, '저장 7').element.checked).toBe(false)
    expect(w.find('a[href$="/menu/favorites"]').exists()).toBe(true)
    await box(w, '저장 7').setValue(true)
    await button(w, '접기')!.trigger('click')
    await button(w, '전체 해제')!.trigger('click')
    await w.get('[aria-label="기본 짐 전체 해제"]').trigger('click')
    expect(button(w, '선택한 짐으로 설정')!.attributes('disabled')).toBeDefined()
    await w.get('[aria-label="기본 짐 전체 선택"]').trigger('click')
    await button(w, '전체보기')!.trigger('click')
    expect(box(w, '저장 7').element.checked).toBe(false)
    await button(w, '전체 선택')!.trigger('click')
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() => expect(calls.posts).toHaveLength(1))
    expect(calls.posts[0]?.catalogItemIds).toEqual([2])
    expect(calls.posts[0]?.favorites?.map((f) => f.favoriteId)).toEqual([1, 2, 3, 4, 5, 6, 7])
  })
  it('내 짐에서 다른 기기가 먼저 고른 경우 최신 등록 상태를 보고 직접 선택한 짐만 다시 추가한다', async () => {
    const calls = serve({ pending: true, items: [], candidates: [candidate(1)] })
    const { router, w } = await mountApp()
    await router.push('/trips/tokyoTrip_42/my-items')
    await vi.waitFor(() => expect(w.text()).toContain('저장 1'))
    const batches: unknown[] = []
    const result = { clientRowId: '1', itemId: null, code: null, findings: null }
    server.use(
      http.post(initialPath, () => HttpResponse.json({ rows: [{ ...result, result: 'SKIPPED' }] })),
      http.get(initialPath, () =>
        HttpResponse.json({
          pending: false,
          items: [],
          candidates: [{ ...candidate(1), alreadyAdded: true, selected: false }],
        }),
      ),
      http.post('*/api/trips/:tripId/items/batch', async ({ request }) => {
        batches.push(await request.json())
        const created = { ...result, result: 'CREATED', itemId: 31, findings: ['INVALID_LOCATION'] }
        return HttpResponse.json({ rows: [created] })
      }),
    )
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('이미 등록됨'))
    expect(box(w, '저장 1').element.checked).toBe(false)
    expect(batches).toHaveLength(0)
    await box(w, '저장 1').setValue(true)
    await button(w, '선택한 짐 추가')!.trigger('click')
    await vi.waitFor(() => expect(batches).toHaveLength(1))
    await vi.waitFor(() => expect(w.text()).toContain('위치를 바꿔 주세요'))
    expect(calls.get).toBe(1)
  })
})

describe('참여 직후 개인 짐 시트', () => {
  it('직접 다시 체크한 기본 짐만 구분하고 복수 추천 중 고르지 않은 짐은 보류한다', async () => {
    const calls = serve()
    const { router, w } = await mountApp()
    const track = vi.spyOn(events, 'trackPacking')
    const requests: unknown[] = []
    const item = {
      itemId: 7,
      name: '상의',
      quantity: 2,
      weightG: 300,
      location: 'CABIN',
      tripCount: 3,
    } satisfies components['schemas']['ItemRecommendation']
    server.use(
      http.post('*/api/trips/:tripId/me/item-recommendations', async ({ request }) => {
        requests.push(await request.json())
        if (requests.length === 2)
          return HttpResponse.json(
            { code: 'INTERNAL_ERROR', message: '다시 시도해요.' },
            { status: 500 },
          )
        return HttpResponse.json({
          items: requests.length === 1 ? [item, { ...item, itemId: 8, name: '샌들' }] : [],
        })
      }),
    )
    await router.push({ path: '/trips/tokyoTrip_42/my-items', state: { suggestItems: true } })
    await vi.waitFor(() => expect(w.text()).toContain('선택한 짐으로 설정'))
    expect(requests).toEqual([])
    await box(w, '상의').setValue(false)
    await box(w, '상의').setValue(true)
    await box(w, '샌들').setValue(true)
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() => expect(calls.posts).toHaveLength(1))
    expect(calls.posts[0]?.manuallySelectedCatalogItemIds).toEqual([idOf('상의')])
    await vi.waitFor(() => expect(w.text()).toContain('자주 챙기는 짐 2개'))
    await button(w, '확인하기')!.trigger('click')
    expect(sheet(w).text()).toContain('2개 · 0.3 kg · 기내')
    expect(sheet(w).text()).toContain('고르지 않은 짐은 이번 여행에서 다시 추천하지 않아요.')
    await box(w, '상의').setValue(true)
    await button(w, '선택한 짐 저장')!.trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('다시 시도해요.'))
    expect(track.mock.calls.map(([event]) => event.name)).toEqual([
      'suggestion_requested',
      'suggestion_shown',
      'suggestion_chosen',
    ])
    await button(w, '선택한 짐 저장')!.trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('자주 챙기는 짐에 저장했어요.'))
    expect(track.mock.calls.slice(3).map(([event]) => event.name)).toEqual([
      'suggestion_chosen',
      'suggestion_saved',
    ])
    expect(new Set(track.mock.calls.map(([, key]) => key)).size).toBe(1)
    const rows = [
      { itemId: 7, action: 'SAVE' },
      { itemId: 8, action: 'LATER' },
    ]
    expect(requests).toEqual([{ rows: [] }, { rows }, { rows }])
  })

  it('내 짐에서 다른 방으로 옮기면 앞 방의 시트를 닫고 새 방의 고를 짐을 묻는다', async () => {
    const asked: string[] = []
    server.use(
      http.get('*/api/trips/:tripId/me/initial-items', ({ params }) => {
        asked.push(String(params.tripId))
        return HttpResponse.json(
          params.tripId === 'tokyoTrip_42'
            ? mockInitialItems
            : ({ pending: false, items: [] } satisfies InitialItemsResponse),
        )
      }),
    )
    const { router, w } = await mountApp()
    await router.push('/trips/tokyoTrip_42/my-items')
    await router.isReady()
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await router.push('/trips/osakaTrip_43/my-items')
    await vi.waitFor(() => expect(asked).toEqual(['tokyoTrip_42', 'osakaTrip_43']))
    await flushPromises()
    expect(sheet(w).exists()).toBe(false)
  })

  it('시트가 열린 채 고를 짐이 없는 방으로 옮기면 화면 제목으로 포커스를 돌려준다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/initial-items', ({ params }) =>
        HttpResponse.json(
          params.tripId === 'tokyoTrip_42'
            ? mockInitialItems
            : ({ pending: false, items: [] } satisfies InitialItemsResponse),
        ),
      ),
    )
    const { router, w } = await mountApp()
    await router.push('/trips/tokyoTrip_42/my-items')
    await router.isReady()
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await router.push('/trips/osakaTrip_43/my-items')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(false))
    await vi.waitFor(() => expect(document.activeElement?.textContent).toBe('내 짐'))
  })

  it('고른 짐을 보내는 중 다른 방으로 옮기면 앞 방의 거절 문구를 띄우지 않는다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/initial-items', ({ params }) =>
        HttpResponse.json(
          params.tripId === 'tokyoTrip_42'
            ? mockInitialItems
            : ({ pending: false, items: [] } satisfies InitialItemsResponse),
        ),
      ),
      http.post('*/api/trips/:tripId/me/initial-items', async () => {
        await delay(100)
        return HttpResponse.json(
          { code: 'INVALID_INPUT', message: '고를 수 없는 짐이 있어요.' } satisfies ErrorResponse,
          { status: 400 },
        )
      }),
    )
    const { router, w } = await mountApp()
    await router.push('/trips/tokyoTrip_42/my-items')
    await router.isReady()
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await router.push('/trips/osakaTrip_43/my-items')
    await new Promise((resolve) => setTimeout(resolve, 250))
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('')
  })

  it('고른 짐을 보내는 중 다른 방으로 옮기면 앞 방의 성공 응답이 새 방의 시트를 닫지 않는다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/initial-items', () => HttpResponse.json(mockInitialItems)),
      http.post('*/api/trips/:tripId/me/initial-items', async () => {
        await delay(100)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router, w } = await mountApp()
    await router.push('/trips/tokyoTrip_42/my-items')
    await router.isReady()
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await router.push('/trips/osakaTrip_43/my-items')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    expect(button(w, '선택한 짐으로 설정')!.attributes('disabled')).toBeUndefined()
    await new Promise((resolve) => setTimeout(resolve, 250))
    await flushPromises()
    expect(sheet(w).exists()).toBe(true)
  })

  it('홈에서 시트가 열린 채 다른 방 홈으로 옮기면 화면 제목으로 포커스를 돌려준다', async () => {
    const { router, w } = await openSheetAtHome()
    await router.push('/trips/osakaTrip_43')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(false))
    await vi.waitFor(() => expect(document.activeElement?.textContent).toBe('여행방 홈'))
  })

  it('참여하거나 방을 만든 직후 홈에 시트를 띄우고 추천 짐, 늘 챙기는 짐 두 칸을 보인다', async () => {
    const { w } = await openSheetAtHome()
    const text = sheet(w).text()
    expect(text).toContain('내 짐은 무엇을 챙길까요?')
    expect(text).toContain('도쿄라서 챙기면 좋은 짐')
    expect(text).toContain(`0/${RECOMMENDED.length} 선택`)
    expect(text).toContain('늘 챙기는 짐')
    expect(text).toContain(`${DEFAULTS.length}/${DEFAULTS.length} 선택`)
    expect(box(w, '수영복').element.checked).toBe(false)
    expect(box(w, '상의').element.checked).toBe(true)
    expect(text).toContain('3개')
    expect(text).toContain('반입 주의')
    expect(button(w, '기본 짐만 쓰기')).toBeDefined()
  })

  it('그냥 홈을 열면 개인 짐을 묻지 않는다', async () => {
    const calls = serve()
    const { router, w } = await mountApp()
    await router.push('/trips/tokyoTrip_42')
    await router.isReady()
    await flushPromises()
    expect(calls.get).toBe(0)
    expect(sheet(w).exists()).toBe(false)
  })

  it('다 고른 방이면 홈에 시트를 띄우지 않는다', async () => {
    serve({ pending: false, items: [] })
    const { router, w } = await mountApp()
    await arriveHome(router)
    expect(sheet(w).exists()).toBe(false)
  })

  it('NT101 수영복·샌들을 더하고 상의를 빼서 설정하면 고른 짐만 보내고 시트를 닫는다', async () => {
    const { calls, w } = await openSheetAtHome()
    await box(w, '수영복').setValue(true)
    await box(w, '샌들').setValue(true)
    await box(w, '상의').setValue(false)
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(false))
    expect(calls.posts).toEqual([
      {
        catalogItemIds: [
          idOf('수영복'),
          idOf('샌들'),
          ...DEFAULTS.filter((i) => i.name !== '상의').map((i) => i.catalogItemId),
        ],
      },
    ])
  })

  it('기본 짐만 쓰기는 체크와 상관없이 늘 챙기는 짐을 모두 보낸다', async () => {
    const { calls, w } = await openSheetAtHome()
    await box(w, '수영복').setValue(true)
    await box(w, '상의').setValue(false)
    await button(w, '기본 짐만 쓰기')!.trigger('click')
    await vi.waitFor(() => expect(calls.posts).toHaveLength(1))
    expect(calls.posts[0]!.catalogItemIds).toEqual(DEFAULTS.map((i) => i.catalogItemId))
  })

  it('NT102 시트를 닫으면 아무것도 보내지 않고, 내 짐에 들어오면 다시 띄운다. 고른 뒤에는 띄우지 않는다', async () => {
    const { calls, router, w } = await openSheetAtHome()
    await sheet(w).trigger('keydown', { key: 'Escape' })
    expect(sheet(w).exists()).toBe(false)
    expect(calls.posts).toEqual([])

    await router.push('/trips/tokyoTrip_42/my-items')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    expect(sheet(w).text()).toContain('도쿄라서 챙기면 좋은 짐')
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(false))

    await router.push('/trips/tokyoTrip_42')
    await router.push('/trips/tokyoTrip_42/my-items')
    await flushPromises()
    expect(sheet(w).exists()).toBe(false)
  })

  it('NT103 추천이 없는 방이면 늘 챙기는 짐만 보이고 설정 버튼 하나만 둔다', async () => {
    serve({ pending: true, items: DEFAULTS })
    const { router, w } = await mountApp()
    await arriveHome(router)
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    expect(sheet(w).text()).not.toContain('챙기면 좋은 짐')
    expect(sheet(w).text()).toContain('늘 챙기는 짐')
    expect(button(w, '기본 짐만 쓰기')).toBeUndefined()
    expect(button(w, '선택한 짐으로 설정')).toBeDefined()
  })

  it('보내는 동안 버튼을 잠그고 시트를 닫지 않는다', async () => {
    const calls = serve()
    server.use(
      http.post('*/api/trips/:tripId/me/initial-items', async ({ request }) => {
        calls.posts.push((await request.json()) as ChooseInitialItemsRequest)
        await delay(50)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router, w } = await mountApp()
    await arriveHome(router)
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    expect(button(w, '선택한 짐으로 설정')!.attributes('disabled')).toBeDefined()
    await sheet(w).trigger('keydown', { key: 'Escape' })
    expect(sheet(w).exists()).toBe(true)
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(false))
    expect(calls.posts).toHaveLength(1)
  })

  it('고른 짐을 서버가 거절하면 문구를 띄우고 고를 짐을 다시 불러온다', async () => {
    const calls = serve()
    server.use(
      http.post('*/api/trips/:tripId/me/initial-items', () =>
        HttpResponse.json(
          { code: 'INVALID_INPUT', message: '고를 수 없는 짐이 있어요.' } satisfies ErrorResponse,
          { status: 400 },
        ),
      ),
    )
    const { router, w } = await mountApp()
    await arriveHome(router)
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() =>
      expect(w.get('[role="status"]').text()).toBe('고를 수 없는 짐이 있어요.'),
    )
    await vi.waitFor(() => expect(calls.get).toBe(2))
    expect(sheet(w).exists()).toBe(true)
  })

  it('방을 만든 직후 홈에서 방장에게도 시트를 띄운다', async () => {
    serve()
    const { router, w } = await mountApp()
    const home = mockTripHome('tokyoTrip_42')
    const tripName = '졸업 여행'
    server.use(
      http.get('*/api/trips/:tripId', () =>
        HttpResponse.json({ ...home, trip: { ...home.trip, tripName } }),
      ),
    )
    window.sessionStorage.setItem(
      'naneozim:trip-create-draft',
      JSON.stringify({
        tripName,
        destination: '도쿄',
        route: 'INTERNATIONAL',
        startDate: '2099-06-10',
        endDate: '2099-06-13',
        hostName: '시온',
      }),
    )
    await router.push('/trips/new')
    await router.isReady()
    await flushPromises()
    await button(w, '다음')!.trigger('click')
    await vi.waitFor(() =>
      expect(button(w, '선택한 짐으로 설정')!.attributes('disabled')).toBeUndefined(),
    )
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    expect(w.text()).toContain('졸업 여행')
    expect(sheet(w).text()).toContain('도쿄라서 챙기면 좋은 짐')
  })
  it('홈에서 한 번 물은 뒤에는 같은 기록으로 돌아오거나 새로 고쳐도 다시 묻지 않는다', async () => {
    const { calls, router, w } = await openSheetAtHome()
    // 브라우저 기록은 state를 덮어쓰기만 하므로 키가 false로 남아야 한다.
    expect(router.options.history.state.pickInitialItems).toBe(false)
    await sheet(w).trigger('keydown', { key: 'Escape' })
    await router.push('/trips/tokyoTrip_42/my-items')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await sheet(w).trigger('keydown', { key: 'Escape' })
    router.back()
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
    await flushPromises()
    expect(sheet(w).exists()).toBe(false)
    expect(calls.get).toBe(2)
  })

  it('시트를 닫으면 포커스를 화면 제목으로 돌려준다', async () => {
    const { router, w } = await openSheetAtHome()
    await sheet(w).trigger('keydown', { key: 'Escape' })
    await vi.waitFor(() => expect(document.activeElement?.textContent).toBe('여행방 홈'))
    await router.push('/trips/tokyoTrip_42/my-items')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await sheet(w).trigger('keydown', { key: 'Escape' })
    await vi.waitFor(() => expect(document.activeElement?.textContent).toBe('내 짐'))
  })

  it('거절된 뒤 다시 물었더니 이미 골랐으면 시트를 닫고 제목으로 포커스를 돌려준다', async () => {
    let gets = 0
    server.use(
      http.get('*/api/trips/:tripId/me/initial-items', () =>
        HttpResponse.json(++gets === 1 ? mockInitialItems : { pending: false, items: [] }),
      ),
      http.post('*/api/trips/:tripId/me/initial-items', () =>
        HttpResponse.json(
          { code: 'INVALID_INPUT', message: '고를 수 없는 짐이 있어요.' } satisfies ErrorResponse,
          { status: 400 },
        ),
      ),
    )
    const { router, w } = await mountApp()
    await arriveHome(router)
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(false))
    await vi.waitFor(() => expect(document.activeElement?.textContent).toBe('여행방 홈'))
  })

  it('고를 짐을 물을 때 로그인이 풀렸으면 로그인으로 보낸다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/initial-items', () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인해 주세요.' } satisfies ErrorResponse,
          { status: 401 },
        ),
      ),
    )
    const { router } = await mountApp()
    await arriveHome(router)
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42'))
  })

  it('고르는 사이 방에서 빠졌으면 문구를 띄우고 내 여행으로 보낸다', async () => {
    serve()
    server.use(
      http.post('*/api/trips/:tripId/me/initial-items', () =>
        HttpResponse.json(
          { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' } satisfies ErrorResponse,
          { status: 404 },
        ),
      ),
    )
    const { router, w } = await mountApp()
    await arriveHome(router)
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await button(w, '선택한 짐으로 설정')!.trigger('click')
    await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.'))
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })
})
