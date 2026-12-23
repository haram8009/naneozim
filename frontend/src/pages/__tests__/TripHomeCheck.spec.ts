import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { demo, mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { deferred } from '@/__tests__/deferred'
import { collectEvents } from '@/__tests__/collectEvents'
import { configureBeta, setBetaConsent } from '@/utils/betaEvents'
import { goToLogin } from '@/router/goToLogin'
import { APP_VERSION } from '@/utils/feedback'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

type CheckItemRequest = components['schemas']['CheckItemRequest']
type ErrorResponse = components['schemas']['ErrorResponse']
type ItemConflictResponse = components['schemas']['ItemConflictResponse']

let wrapper: VueWrapper | undefined
afterEach(() => {
  setBetaConsent(false)
  configureBeta('')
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

const path = '*/api/trips/:tripId/distribution/apply'
async function click(label: string) {
  const button = wrapper!.findAll('button').find((b) => b.text() === label)
  await button!.trigger('click')
  await flushPromises()
}
async function distribute() {
  await open('/trips/autoTrip_271')
  await click('자동 분배하기')
}
const dialog = () => wrapper!.get('[role="dialog"]').text()

it('새로 나눈 짐은 가방별로 묶고 전체 무게는 접어 둔다', async () => {
  await distribute()
  const sheet = wrapper!.get('[role="dialog"]')
  const rows = sheet.findAll('li').map((row) => row.text())
  expect(rows).toHaveLength(2)
  expect(rows[0]).toMatch(/시온.*기내.*멀티탭.*\+0\.4 kg/)
  expect(rows[1]).toMatch(/하람.*위탁.*구급상자.*\+0\.6 kg/)
  expect(sheet.get('details').element.hasAttribute('open')).toBe(false)
  expect(sheet.get('details').text()).toContain('민지')
  expect(dialog()).not.toContain('9 kg → 9 kg')
})

it.each([true, false])(
  '같은 가방에 추가된 두 짐의 차이는 한 번만 보인다 (항공편 %s)',
  async (flight) => {
    const bag = { cabinTotalG: 7200, checkedTotalG: 0, cabinOverG: 200, checkedOverG: 0 }
    const location = flight ? ('CABIN' as const) : null
    server.use(
      http.post('*/api/trips/:tripId/distribution/preview', () =>
        HttpResponse.json<components['schemas']['DistributionPreview']>({
          status: 'FEASIBLE',
          previewId: null,
          expiresAt: null,
          assignments: [1, 2].map((itemId) => ({ itemId, memberId: 1, location })),
          totals: [
            {
              memberId: 1,
              beforeG: 7200,
              afterG: 7240,
              bagBefore: flight ? bag : null,
              bagAfter: flight ? { ...bag, cabinTotalG: 7240, cabinOverG: 240 } : null,
            },
          ],
          overG: flight ? { before: 200, after: 240 } : null,
          blockers: [],
          excluded: [],
          myWarnings: [],
        }),
      ),
    )
    await distribute()
    const sheet = wrapper!.get('[role="dialog"]')
    expect(sheet.findAll('li')).toHaveLength(1)
    expect(sheet.get('li').text()).toContain('멀티탭, 구급상자')
    expect(dialog().match(/\+0\.04 kg/g)).toHaveLength(1)
    expect(dialog()).not.toContain('이대로 나누기')
    const showsOver = sheet
      .findAll('p')
      .some((p) => !p.element.closest('details') && p.text().includes('기내 0.24 kg 초과'))
    expect(showsOver).toBe(flight)
    expect(sheet.get('details').text()).toContain(
      flight ? '초과 0.2 kg → 0.24 kg' : '전체 7.2 kg → 7.24 kg',
    )
    expect(dialog().includes('기내')).toBe(flight)
  },
)

it('바로 중복 적용을 막고 150ms 이후에만 대기 화면을 연다', async () => {
  const pending = deferred()
  let calls = 0
  server.use(
    http.post(path, async () => {
      calls++
      await pending.promise
      return HttpResponse.json({ previewId: crypto.randomUUID(), appliedItemIds: [1] })
    }),
  )
  await distribute()
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  await click('이대로 나누기')
  await vi.advanceTimersByTimeAsync(149)
  expect(dialog()).toContain('자동 분배 미리보기')
  const sheet = wrapper!.get('[role="dialog"]')
  expect(sheet.findAll('button').every((b) => b.element.disabled)).toBe(true)
  await sheet.trigger('keydown.esc')
  await vi.advanceTimersByTimeAsync(1)
  expect(dialog()).toContain('공용 짐을 나누고 있어요')
  expect(calls).toBe(1)
  pending.resolve()
  await flushPromises()
  expect(dialog()).not.toContain('공용 짐을 나누고 있어요')
})

it('적용 중 화면을 떠나도 성공 응답은 한 번 센다', async () => {
  const events = collectEvents()
  const pending = deferred()
  const planId = crypto.randomUUID()
  let requested: string | undefined
  server.use(
    http.post('*/api/trips/:tripId/distribution/preview', () =>
      HttpResponse.json<components['schemas']['DistributionPreview']>({
        status: 'OPTIMAL',
        previewId: planId,
        expiresAt: new Date(Date.now() + 900000).toISOString(),
        assignments: [{ itemId: 1, memberId: 1, location: null }],
        totals: [],
        overG: null,
        blockers: [],
        excluded: [],
        myWarnings: [],
      }),
    ),
    http.post<{ tripId: string }, components['schemas']['ApplyDistributionRequest']>(
      path,
      async ({ request }) => {
        const { previewId } = await request.json()
        requested = previewId
        await pending.promise
        return HttpResponse.json<components['schemas']['ApplyDistributionResponse']>({
          previewId,
          appliedItemIds: [1],
        })
      },
    ),
  )
  await distribute()
  await click('이대로 나누기')
  wrapper!.unmount()
  wrapper = undefined
  pending.resolve()
  await vi.waitFor(() => expect(events.slice(2)).toEqual(['distribution_applied']))
  expect(requested).toBe(planId)
})

it('동의가 늦게 복원되면 현재 실행 가능한 상태만 기록한다', async () => {
  const events = collectEvents(false)
  await distribute()
  expect(events).toEqual([])
  setBetaConsent(true)
  await flushPromises()
  expect(events).toEqual(['distribution_ready'])
})

it('폴링과 자동 배정을 제외하고 적용한 짐의 직접 재배정만 센다', async () => {
  const original = structuredClone(demo)
  try {
    demo.trip.startDate = '2099-12-13'
    const payloads: unknown[] = []
    const events = collectEvents(true, payloads)
    await distribute()
    document.dispatchEvent(new Event('visibilitychange'))
    await flushPromises()
    await click('이대로 나누기')
    await click('여행방으로 돌아가기')
    expect(events).toEqual(['distribution_ready', 'distribution_preview', 'distribution_applied'])
    await wrapper!.get('[aria-label="멀티탭 가져갈 사람 바꾸기, 지금 나"]').trigger('click')
    await wrapper!
      .get('[role="dialog"]')
      .findAll('label')
      .find((l) => l.text().includes('하람'))!
      .get('input[type="radio"]')
      .setValue(true)
    await click('확인')
    expect(events.slice(3)).toEqual(['reassigned'])
    expect(payloads).toEqual(
      events.map((event) => ({
        api_key: 'phc_fixture',
        event,
        properties: {
          distinct_id: expect.stringMatching(/^[a-f0-9-]{36}$/),
          $ip: null,
          $process_person_profile: false,
          version: APP_VERSION,
          betaCohort: 'REAL',
        },
      })),
    )
  } finally {
    Object.assign(demo, original)
  }
})

it.each([true, false])(
  '거부하거나 응답 전에 철회하면 전송하지 않는다 (최초 동의 %s)',
  async (allow) => {
    const events = collectEvents(allow)
    server.use(
      http.post(path, () => {
        if (allow) {
          setBetaConsent(false)
          setBetaConsent(true)
        }
        return HttpResponse.json({ previewId: crypto.randomUUID(), appliedItemIds: [1] })
      }),
    )
    await distribute()
    await click('이대로 나누기')
    expect(events).toEqual(allow ? ['distribution_ready', 'distribution_preview'] : [])
  },
)

it('시간 초과는 유효한 미리보기로 세지 않는다', async () => {
  const events = collectEvents()
  server.use(
    http.post('*/api/trips/:tripId/distribution/preview', () =>
      HttpResponse.json<components['schemas']['DistributionPreview']>({
        status: 'TIMEOUT',
        previewId: null,
        expiresAt: null,
        overG: null,
        excluded: [],
        myWarnings: [],
        blockers: [],
        assignments: [],
        totals: [],
      }),
    ),
  )
  await distribute()
  expect(dialog()).toContain('계산 시간')
  expect(events).toEqual(['distribution_ready'])
})

it('미확정 멤버와 무게가 없는 공용 짐을 안내한다', async () => {
  const events = collectEvents()
  const home = mockTripHome('tokyoTrip_42')
  home.sharedItems[0]!.weightG = null
  server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
  await distribute()
  expect(dialog()).toContain('하람')
  expect(events).toEqual([])
  expect(dialog()).toContain('멀티탭')
  expect(dialog()).not.toContain('이대로 나누기')
})
it.each([409, 410])('%i이면 이전 안을 버리고 다시 계산한다', async (status) => {
  const code = status === 409 ? 'DISTRIBUTION_CONFLICT' : 'DISTRIBUTION_EXPIRED'
  const error = { code, message: '다시 계산해 주세요.' }
  server.use(http.post(path, () => HttpResponse.json(error, { status })))
  await distribute()
  expect(dialog()).toContain('멀티탭')
  expect(dialog()).not.toContain('구급상자를 확인')
  expect(dialog()).toContain('5 kg → 5.4 kg')
  await click('이대로 나누기')
  expect(dialog()).not.toContain('이대로 나누기')
  await click('다시 계산')
  expect(dialog()).toContain('이대로 나누기')
})
it.each(['차단', '주의', '유지'])(
  '재시도 키를 유지하고 본인 결과만 보여 준다 (%s)',
  async (result) => {
    const keys: string[] = []
    const events = collectEvents()
    const issue = { type: 'CARRIAGE_LIMITED', itemId: 3 }
    const me = {
      ...mockMyItems(),
      confirmedAt: result === '유지' ? '2026-12-23T00:00:00Z' : null,
      confirmBlockers: result === '차단' ? [{ ...issue, type: 'CARRIAGE_FORBIDDEN' }] : [],
      confirmWarnings: result === '주의' ? [issue] : [],
    }
    server.use(
      http.post(path, ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key')!)
        return keys.length === 1
          ? HttpResponse.error()
          : HttpResponse.json({ previewId: crypto.randomUUID(), appliedItemIds: [1, 2] })
      }),
      http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(me)),
    )
    await distribute()
    await click('이대로 나누기')
    expect(keys).toHaveLength(1)
    expect(events).toEqual(['distribution_ready', 'distribution_preview'])
    await click('다시 적용')
    expect(events.slice(2)).toEqual(['distribution_applied'])
    expect(keys[0]).toBeTruthy()
    expect(keys[1]).toBe(keys[0])
    const label = result === '차단' ? '보관 위치 선택' : '주의 사항 확인'
    if (result !== '유지') await click(label)
    const expected = result === '유지' ? '확정을 유지' : '110V 어댑터'
    await vi.waitFor(() => expect(dialog()).toContain(expected))
  },
)
it('다른 멤버의 가방 여유가 바뀌면 미리보기를 버린다', async () => {
  demo.me = { memberId: 2, isHost: false }
  await distribute()
  expect(dialog()).toContain('구급상자를 확인')
  expect(dialog()).not.toContain('멀티탭을 확인')
  const changed = structuredClone(demo)
  changed.members[0]!.bagRemainingPercent = 20
  server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(changed)))
  document.dispatchEvent(new Event('visibilitychange'))
  await flushPromises()
  expect(dialog()).toContain('다시 계산')
})
it('적용 후 새 담당은 미체크이고 기존 담당과 체크는 유지한다', async () => {
  await distribute()
  await click('이대로 나누기')
  await click('여행방으로 돌아가기')
  const w = wrapper!
  expect(box(w, '멀티탭').element.checked).toBe(false)
  await w.get('button[aria-expanded="false"]').trigger('click')
  expect(box(w, '포켓 와이파이').element.checked).toBe(true)
  for (const name of ['멀티탭', '포켓 와이파이'])
    expect(w.get(`[aria-label="${name} 가져갈 사람 바꾸기, 지금 나"]`)).toBeTruthy()
})
