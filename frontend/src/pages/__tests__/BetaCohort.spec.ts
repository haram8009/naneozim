import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createWebHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { collectEvents } from '@/__tests__/collectEvents'
import type { SentEvent } from '@/__tests__/betaMetrics'
import { deferred } from '@/__tests__/deferred'
import { mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { configureBeta, setBetaConsent } from '@/utils/betaEvents'
import { APP_VERSION } from '@/utils/feedback'

type S = components['schemas']
type Cohort = S['BetaCohort'] | null | undefined
vi.setConfig({ testTimeout: 20000 })

// 분류는 모듈에 방마다 남으므로 테스트마다 다른 방을 쓴다.
let sequence = 0
const cohorts = new Map<string, Cohort>()
function room(cohort: Cohort) {
  const id = 'cohortRm_' + String(++sequence).padStart(3, '0')
  cohorts.set(id, cohort)
  return id
}

let wrapper: VueWrapper
let router: ReturnType<typeof createAppRouter>
let sent: SentEvent[]
const summary = () => sent.map(({ event, properties }) => [event, properties.betaCohort])

beforeEach(() => {
  const payloads: unknown[] = []
  collectEvents(true, payloads)
  sent = payloads as SentEvent[]
  // undefined면 JSON에서 빠져 분류를 모르는 옛 서버의 응답이 된다.
  server.use(
    http.get<{ tripId: string }>('*/api/trips/:tripId', ({ params: { tripId } }) => {
      const home = mockTripHome(tripId)
      return HttpResponse.json({ ...home, trip: { ...home.trip, betaCohort: cohorts.get(tripId) } })
    }),
    http.get<{ tripId: string }>('*/api/trips/:tripId/me/items', ({ params: { tripId } }) =>
      HttpResponse.json({ ...mockMyItems(), betaCohort: cohorts.get(tripId) }),
    ),
  )
  router = createAppRouter(createWebHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
})
afterEach(() => {
  wrapper.unmount()
  setBetaConsent(false)
  configureBeta('')
  sessionStorage.clear()
  localStorage.clear()
})

async function go(path: string) {
  await router.push(path)
  await flushPromises()
}
async function press(name: string) {
  const button = () => wrapper.findAll('button').find((b) => b.text() === name)
  await vi.waitFor(() => {
    expect(button()).toBeDefined()
    expect(button()!.attributes('disabled')).toBeUndefined()
  })
  await button()!.trigger('click')
  await flushPromises()
}
async function check(name = '옷') {
  const box = `input[aria-label="${name}"]`
  await vi.waitFor(() => expect(wrapper.find(box).exists()).toBe(true))
  await wrapper.get(box).setValue(true)
  await flushPromises()
}
const field = (label: string) => {
  const found = wrapper.findAll('label').find((l) => l.text().startsWith(label))!
  return wrapper.get(`[id="${found.attributes('for')}"]`)
}

it.each([
  { label: '실제 방', cohort: 'REAL' as const, expected: 'REAL' },
  { label: '모의 방', cohort: 'DEMO' as const, expected: 'DEMO' },
  { label: '미분류 방', cohort: null, expected: undefined },
  { label: '옛 서버의 방', cohort: undefined, expected: undefined },
])(
  '$label의 화면을 홈을 거치지 않고 바로 열어도 분류는 $expected다',
  async ({ cohort, expected }) => {
    // 화면마다 처음 여는 방으로 한다. 앞 화면이 알아낸 분류에 기대지 않는지 본다.
    await go(`/trips/${room(cohort)}/my-items`)
    await check()
    await vi.waitFor(() => expect(sent).toHaveLength(1))
    await go(`/trips/${room(cohort)}/my-items/baggage`)
    await press('저장하기')
    await vi.waitFor(() => expect(sent).toHaveLength(2))
    await go(`/trips/${room(cohort)}/expenses`)
    await vi.waitFor(() => expect(sent).toHaveLength(3))
    await go(`/trips/${room(cohort)}/shared-items/new`)
    await field('무엇을 가져가나요?').setValue('비밀소품')
    await press('공용 짐 추가')
    await vi.waitFor(() => expect(sent).toHaveLength(4))
    await go(`/trips/${room(cohort)}`)
    await press('초대')
    await vi.waitFor(() => expect(sent).toHaveLength(5))

    expect(summary()).toEqual([
      ['item_checked', expected],
      ['baggage_saved', expected],
      ['settlement_view', expected],
      ['item_added', expected],
      ['invite_share', expected],
    ])
    for (const { properties } of sent) {
      const { durationSeconds: _, betaCohort, ...common } = properties
      expect(betaCohort).toBe(expected)
      expect(common).toEqual({
        distinct_id: expect.stringMatching(/^[a-f0-9-]{36}$/),
        version: APP_VERSION,
        $ip: null,
        $process_person_profile: false,
      })
    }
    expect(JSON.stringify(sent)).not.toMatch(/cohortRm|비밀|시온|trips/)
  },
)

it('실제 방의 저장 응답이 모의 방으로 옮긴 뒤 와도 실제 방의 분류로 보낸다', async () => {
  const [real, demo] = [room('REAL'), room('DEMO')]
  const answer = deferred()
  server.use(
    http.post(
      '*/api/trips/:tripId/items/:itemId/check',
      async () => {
        await answer.promise
        return HttpResponse.json(mockMyItems().items[0]!.item)
      },
      { once: true },
    ),
  )
  await go(`/trips/${real}/my-items`)
  await check()
  await go(`/trips/${demo}/my-items`)
  await check('보조배터리 10000mAh')
  await vi.waitFor(() => expect(summary()).toEqual([['item_checked', 'DEMO']]))
  answer.resolve()
  await vi.waitFor(() =>
    expect(summary()).toEqual([
      ['item_checked', 'DEMO'],
      ['item_checked', 'REAL'],
    ]),
  )
})

it('방 분류를 받기 전에 생긴 이벤트에는 앞 방의 분류를 넣지 않는다', async () => {
  await go(`/trips/${room('REAL')}/my-items`)
  await check()
  await vi.waitFor(() => expect(summary()).toEqual([['item_checked', 'REAL']]))
  const answer = deferred()
  server.use(
    http.get('*/api/trips/:tripId/me/items', async () => {
      await answer.promise
      return HttpResponse.json({ ...mockMyItems(), betaCohort: 'DEMO' })
    }),
  )
  await go(`/trips/${room('DEMO')}/my-items/new`)
  await field('무엇을 챙기나요?').setValue('비밀소품')
  await press('추가')
  await vi.waitFor(() => expect(sent.length).toBeGreaterThan(1))
  expect(summary()[1]).toEqual(['item_added', undefined])
  answer.resolve()
})

it.each([
  { path: '/trips/new', expected: 'REAL' },
  { path: '/beta/demo', expected: 'DEMO' },
])('$path로 만들면 추천과 만들기 이벤트에 $expected를 넣는다', async ({ path, expected }) => {
  await go(path)
  await field('여행명').setValue('비밀여행')
  await field('여행지').setValue('비밀도시')
  await wrapper
    .findAll('label')
    .find((l) => l.text() === '국내')!
    .get('input')
    .setValue(true)
  await wrapper.get('button[aria-expanded]').trigger('click')
  for (let i = 0; i < 2; i++) await wrapper.get('button[aria-label$=", 오늘"]').trigger('click')
  await field('여행방에서 쓸 내 이름').setValue('비밀이름')
  await press('다음')
  await vi.waitFor(() => expect(summary()).toEqual([['suggestion_shown', expected]]))
  for (const box of wrapper.findAll('main input[type="checkbox"]')) await box.setValue(true)
  await press('선택한 짐으로 설정')
  await vi.waitFor(() =>
    expect(summary().slice(0, 3)).toEqual([
      ['suggestion_shown', expected],
      ['trip_saved', expected],
      ['suggestion_saved', expected],
    ]),
  )
})

it.each<{ cohort: Cohort; expected: string | undefined }>([
  { cohort: 'REAL', expected: 'REAL' },
  { cohort: 'DEMO', expected: 'DEMO' },
  { cohort: null, expected: undefined },
  { cohort: undefined, expected: undefined },
])('$cohort 방에 참여하면 미리보기에는 없고 참여에는 $expected다', async ({ cohort, expected }) => {
  const tripId = room(cohort)
  server.use(
    http.post('*/api/invites/:token/join', () =>
      HttpResponse.json({ tripId, memberId: 5, betaCohort: cohort }, { status: 201 }),
    ),
  )
  await go('/invites/secret-token')
  await go('/invites/secret-token/name')
  await wrapper.get('input').setValue('비밀이름')
  await press('참여 완료')
  await vi.waitFor(() =>
    expect(summary().slice(0, 2)).toEqual([
      ['invite_view', undefined],
      ['join_saved', expected],
    ]),
  )
})
