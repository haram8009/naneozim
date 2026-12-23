import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createWebHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { betaMetrics, type SentEvent } from '@/__tests__/betaMetrics'
import { collectEvents } from '@/__tests__/collectEvents'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { APP_VERSION } from '@/utils/feedback'
import { betaConsent, configureBeta, initBeta, setBetaConsent, trackBeta } from '@/utils/betaEvents'

type S = components['schemas']
// 한 테스트가 여러 화면을 열어, 바쁜 컴퓨터에서는 기본 5초를 넘긴다.
vi.setConfig({ testTimeout: 20000 })
vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

const ROOM = '/trips/tokyoTrip_42'
const FAILED = {
  code: 'INTERNAL_ERROR',
  message: '비밀여권을 저장하지 못했어요.',
} satisfies S['ErrorResponse']
let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>
/** 나간 요청을 우리 API와 그 밖의 곳으로 나눠 모은다. */
let api: string[]
let outside: string[]

beforeEach(() => {
  api = []
  outside = []
  server.events.on('request:start', ({ request }) => {
    const { origin, pathname } = new URL(request.url)
    if (origin !== location.origin) outside.push(request.url)
    else if (pathname.startsWith('/api/')) api.push(`${request.method} ${pathname}`)
  })
})
afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
  setBetaConsent(false)
  configureBeta('')
  server.events.removeAllListeners()
  sessionStorage.clear()
  localStorage.clear()
  vi.restoreAllMocks()
})

async function go(path: string) {
  if (!wrapper) {
    router = createAppRouter(createWebHistory())
    wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  }
  await router.push(path)
  await router.isReady()
  await flushPromises()
}
const button = (name: string) => wrapper!.findAll('button').find((b) => b.text() === name)
async function press(name: string) {
  await vi.waitFor(() => {
    expect(button(name)).toBeDefined()
    expect(button(name)!.attributes('disabled')).toBeUndefined()
  })
  await button(name)!.trigger('click')
  await flushPromises()
}
function field(label: string) {
  const found = wrapper!.findAll('label').find((l) => l.text() === label)!
  return wrapper!.get<HTMLInputElement>(`[id="${found.attributes('for')}"]`)
}
function toggle(label: string) {
  return wrapper!
    .findAll('[role="switch"]')
    .find((s) => wrapper!.get(`#${s.attributes('aria-labelledby')}`).text() === label)!
}
async function flip(label: string) {
  await vi.waitFor(() => expect(toggle(label)).toBeDefined())
  await toggle(label).trigger('click')
  await flushPromises()
}
/** 화면으로 돌아온 것처럼 다시 조회하고, 조회가 실제로 나갔는지 본다. */
async function poll() {
  const gets = () => api.filter((call) => call.startsWith('GET ')).length
  const before = gets()
  document.dispatchEvent(new Event('visibilitychange'))
  await vi.waitFor(() => expect(gets()).toBeGreaterThan(before))
  await flushPromises()
}
async function check(name: string) {
  await vi.waitFor(() => expect(wrapper!.find(`input[aria-label="${name}"]`).exists()).toBe(true))
  await wrapper!.get(`input[aria-label="${name}"]`).setValue(true)
  await flushPromises()
}
async function addShared(name: string) {
  await go(ROOM + '/shared-items/new')
  await field('무엇을 가져가나요?').setValue(name)
  await press('공용 짐 추가')
}
async function sendFeedback() {
  await go('/feedback')
  await wrapper!.get('input[value="BUG"]').setValue()
  await wrapper!.get('textarea').setValue('비밀여권이 안 보여요')
  await press('보내기')
}
async function join() {
  await go('/invites/secret-token')
  await go('/invites/secret-token/name')
  await wrapper!.get('input').setValue('비밀이름')
  await press('참여 완료')
}
/** 처음 한 번은 실패하고 그다음부터 기본 응답을 준다. */
const failOnce = (method: 'post' | 'patch' | 'put', path: string) =>
  server.use(
    http[method]('*/api' + path, () => HttpResponse.json(FAILED, { status: 500 }), { once: true }),
  )
const settle = () => new Promise((resolve) => setTimeout(resolve, 20))

it.each([
  { ai: true, beta: true },
  { ai: true, beta: false },
  { ai: false, beta: true },
  { ai: false, beta: false },
])('AI 전송 $ai · 이용 분석 $beta를 고르면 서로 바꾸지 않고 각자 보낸다', async ({ ai, beta }) => {
  const changes: S['UpdateAiPreferencesRequest'][] = []
  const saved: S['AiPreferencesResponse'] = {
    textEnabled: !ai,
    photoAcknowledged: null,
    noticeVersion: { text: 2, photo: 1 },
    available: { text: true, photo: true },
  }
  server.use(
    http.get('*/api/me/ai-preferences', () => HttpResponse.json(saved)),
    http.patch<never, S['UpdateAiPreferencesRequest']>(
      '*/api/me/ai-preferences',
      async ({ request }) => {
        const body = await request.json()
        changes.push(body)
        saved.textEnabled = body.enabled
        return HttpResponse.json(saved)
      },
    ),
  )
  const events = collectEvents(!beta)
  await go('/account/ai')
  await flip('물품명 자동 분석')
  expect(betaConsent.value).toBe(!beta)
  await go('/account/usage')
  await (beta ? press('동의하기') : flip('이용 기록 전송'))
  expect(betaConsent.value).toBe(beta)
  expect(changes).toEqual([{ channel: 'TEXT', enabled: ai, noticeVersion: 2 }])

  await go(ROOM + '/my-items')
  await check('옷')
  await go(ROOM + '/my-items/new')
  await field('무엇을 챙기나요?').setValue('비밀소품')
  await field('무엇을 챙기나요?').trigger('blur')
  await vi.waitFor(() => expect(events).toEqual(beta ? ['item_checked'] : []))
  const analyses = () => api.filter((call) => call.endsWith('/item-analyses')).length
  await vi.waitFor(() => expect(analyses()).toBe(ai ? 1 : 0))
  await settle()
  expect(analyses()).toBe(ai ? 1 : 0)
})

/** 동의하고 한 건을 보낸 뒤 화면에서 그만둔다. */
async function agreeThen(state: string, events: string[]) {
  await go('/account/usage')
  await press('동의하기')
  await go(ROOM + '/my-items')
  await check('옷')
  await vi.waitFor(() => expect(events).toEqual(['item_checked']))
  await go({ 탈퇴: '/account/withdraw', 철회: '/account/usage' }[state] ?? '/account')
  if (state === '철회') await flip('이용 기록 전송')
  if (state === '로그아웃') await press('로그아웃')
  if (state === '탈퇴') {
    await wrapper!.get('input[type="checkbox"]').setValue(true)
    await press('탈퇴하기')
  }
  await vi.waitFor(() => expect(betaConsent.value).toBe(false))
}

it.each(['동의 전', '철회', '로그아웃', '탈퇴'])(
  '%s에는 우리 API만 부르고 분석 도구로는 보내지 않는다',
  async (state) => {
    const events = collectEvents(false)
    if (state !== '동의 전') await agreeThen(state, events)
    expect(betaConsent.value).toBe(false)
    api.length = outside.length = 0
    // 새로고침해도 지난 동의를 되살리지 않는다.
    server.use(http.get('*/beta-key.txt', () => HttpResponse.text('phc_fixture')))
    await initBeta()
    await go(ROOM + '/my-items')
    await check('보조배터리 10000mAh')
    await go(ROOM + '/expenses')
    await addShared('비밀소품')
    await sendFeedback()
    await join()
    await settle()
    expect(api).toContain('POST /api/trips/tokyoTrip_42/items/201/check')
    expect(api).toContain('POST /api/trips/tokyoTrip_42/items')
    expect(api).toContain('POST /api/feedback')
    expect(api).toContain('POST /api/invites/secret-token/join')
    expect(outside).toEqual([])
  },
)

it.each([
  { state: '철회', left: 1 },
  { state: '로그아웃', left: 0 },
  { state: '탈퇴', left: 0 },
])('두 탭이 동의한 뒤 한 탭에서 $state하면 다른 탭은 $left건을 보낸다', async ({ state, left }) => {
  const events = collectEvents(false)
  const path = '/src/utils/betaEvents.ts?other=' + state
  const other = (await import(/* @vite-ignore */ path)) as typeof import('@/utils/betaEvents')
  other.configureBeta('phc_fixture')
  other.setBetaConsent(true)
  await agreeThen(state, events)
  await settle()
  expect(other.betaConsent.value).toBe(left === 1)
  events.length = 0
  other.trackBeta({ name: 'login_start' })
  await settle()
  expect(events).toHaveLength(left)
  other.setBetaConsent(false)
})

it('로그인에서 돌아온 첫 진입만 한 번 세고 로그아웃한 뒤에는 잇지 않는다', async () => {
  const events = collectEvents()
  server.use(http.get('*/beta-key.txt', () => HttpResponse.text('phc_fixture')))
  trackBeta({ name: 'login_start' })
  await initBeta()
  await initBeta()
  await vi.waitFor(() => expect(events).toEqual(['login_start', 'login_result']))
  trackBeta({ name: 'login_start' })
  setBetaConsent(false)
  await initBeta()
  await settle()
  expect(events.filter((name) => name === 'login_result')).toHaveLength(1)
})

it('실패한 요청은 세지 않고, 다시 보내 성공하면 폴링이 와도 한 번만 센다', async () => {
  const events = collectEvents()
  failOnce('post', '/trips/:tripId/items/:itemId/check')
  await go(ROOM + '/my-items')
  await check('옷')
  await settle()
  expect(events).toEqual([])
  await check('옷')
  await poll()
  await vi.waitFor(() => expect(events).toEqual(['item_checked']))

  failOnce('post', '/trips/:tripId/items')
  await addShared('비밀소품')
  await press('공용 짐 추가')
  await vi.waitFor(() => expect(events.slice(1)).toEqual(['item_added']))

  await go(ROOM + '/expenses')
  await poll()
  failOnce('post', '/trips/:tripId/expenses')
  await wrapper!.get('button[aria-label="지출 추가"]').trigger('click')
  await field('금액').setValue('30000')
  await field('어디에 썼나요?').setValue('비밀식당')
  await press('지출 등록')
  await press('지출 등록')
  await poll()
  await vi.waitFor(() => expect(events.slice(2)).toEqual(['settlement_view', 'expense_saved']))

  failOnce('post', '/feedback')
  await sendFeedback()
  await press('다시 보내기')
  await vi.waitFor(() => expect(events.slice(4)).toEqual(['feedback_saved']))
  await settle()
  expect(events).toHaveLength(5)
})

it('직접 맡기·확정·허용량·초대·방 만들기도 실패하면 세지 않고 성공할 때 한 번 센다', async () => {
  const events = collectEvents()
  const expected: string[] = []
  const once = async (name: string) => {
    expected.push(name)
    await vi.waitFor(() => expect(events).toEqual(expected))
  }
  const assignMe = async () => {
    const label = '멀티탭 가져갈 사람 정하기'
    await vi.waitFor(() => expect(wrapper!.find(`[aria-label^="${label}"]`).exists()).toBe(true))
    await wrapper!.get(`[aria-label^="${label}"]`).trigger('click')
    const me = wrapper!.findAll('[role="dialog"] label').find((l) => l.text().includes('시온'))!
    await me.get('input').setValue(true)
    await press('확인')
  }
  failOnce('post', '/trips/:tripId/items/:itemId/assignee')
  await go(ROOM)
  await assignMe()
  await assignMe()
  await once('self_assigned')
  await press('초대')
  await once('invite_share')

  failOnce('post', '/trips/:tripId/me/confirmation')
  await go(ROOM + '/my-items')
  await press('목록 확정')
  await press('목록 확정')
  await poll()
  await once('list_confirmed')

  failOnce('put', '/trips/:tripId/me/baggage')
  await go(ROOM + '/my-items/baggage')
  await press('저장하기')
  await press('저장하기')
  await once('baggage_saved')

  failOnce('post', '/trips')
  await go('/trips/new')
  const input = (label: string) => {
    const found = wrapper!.findAll('label').find((l) => l.text().startsWith(label))!
    return wrapper!.get(`[id="${found.attributes('for')}"]`)
  }
  await input('여행명').setValue('비밀여행')
  await input('여행지').setValue('비밀도시')
  await wrapper!
    .findAll('label')
    .find((l) => l.text() === '국내')!
    .get('input')
    .setValue(true)
  await wrapper!.get('button[aria-expanded]').trigger('click')
  for (let i = 0; i < 2; i++) await wrapper!.get('button[aria-label$=", 오늘"]').trigger('click')
  await input('여행방에서 쓸 내 이름').setValue('비밀이름')
  await press('다음')
  await once('suggestion_shown')
  await press('선택한 짐으로 설정')
  await press('선택한 짐으로 설정')
  // 기본 짐만 저장해 suggestion_saved는 없다. 새 방의 홈에서 개인 짐 추천이 다시 보인다.
  expected.push('trip_saved')
  await once('suggestion_shown')
})

it('자동 조회와 추천 노출은 직접 선택·저장과 다른 사건이고 다시 저장해도 늘지 않는다', async () => {
  const events = collectEvents()
  const item = {
    itemId: 7,
    name: '비밀상의',
    quantity: 1,
    weightG: 300,
    location: 'CABIN',
    tripCount: 3,
  } satisfies S['ItemRecommendation']
  let calls = 0
  server.use(
    http.post('*/api/trips/:tripId/me/item-recommendations', () => {
      calls += 1
      if (calls === 2) return HttpResponse.json(FAILED, { status: 500 })
      return HttpResponse.json({
        items: calls === 1 ? [item] : [],
      } satisfies S['ItemRecommendationsResponse'])
    }),
  )
  await go('/trips')
  await router.push({ path: ROOM + '/my-items', state: { suggestItems: true } })
  const shown = ['suggestion_requested', 'suggestion_shown']
  await vi.waitFor(() => expect(events).toEqual(shown))
  await poll()
  await settle()
  expect(calls).toBe(1)
  expect(events).toEqual(shown)
  await press('저장')
  await press('저장')
  await vi.waitFor(() => expect(events.slice(2)).toEqual(['suggestion_chosen', 'suggestion_saved']))
})

it('오류가 섞인 여행에서도 정한 칸만 보내고 집계식이 기대값과 맞는다', async () => {
  const payloads: unknown[] = []
  const events = collectEvents(true, payloads)
  let now = 0
  vi.spyOn(performance, 'now').mockImplementation(() => now)
  failOnce('post', '/invites/:token/join')
  await join()
  await press('참여 완료')
  for (const seconds of [10, 0, 35, 15]) {
    await go(ROOM + '/shared-items/new')
    now += seconds * 1000
    await addShared('비밀소품')
  }
  failOnce('patch', '/trips/:tripId/items/:itemId')
  await go(ROOM + '/shared-items/4')
  await field('무엇을 가져가나요?').setValue('비밀소품')
  await press('저장하기')
  await press('저장하기')
  await vi.waitFor(() => expect(events[events.length - 1]).toBe('item_edited'))
  await go(ROOM + '/shared-items/4')
  await press('공용 짐 삭제')
  await press('지우기')
  await vi.waitFor(() => expect(events).toHaveLength(9))

  const sent = payloads as (SentEvent & { api_key: string })[]
  expect(events).toEqual([
    'invite_view',
    'join_saved',
    'suggestion_shown',
    ...Array(4).fill('item_added'),
    'item_edited',
    'item_deleted',
  ])
  const ids = new Set(sent.map((e) => e.properties.distinct_id))
  expect(ids.size).toBe(1)
  for (const { api_key, event, properties, ...rest } of sent) {
    expect([api_key, rest]).toEqual(['phc_fixture', {}])
    const { durationSeconds, ...common } = properties
    expect(typeof durationSeconds).toBe(event === 'item_added' ? 'number' : 'undefined')
    expect(common).toEqual({
      distinct_id: expect.stringMatching(/^[a-f0-9-]{36}$/),
      version: APP_VERSION,
      ...(event !== 'invite_view' && { betaCohort: 'REAL' }),
      $ip: null,
      $process_person_profile: false,
    })
  }
  expect(JSON.stringify(sent)).not.toMatch(/비밀|secret|tokyoTrip|\/|시온/)
  expect(new Set(outside)).toEqual(new Set(['https://us.i.posthog.com/i/v0/e/']))
  expect(betaMetrics(sent, 'REAL')).toEqual({
    averageSeconds: 15,
    candidateSaveRate: null,
    checkedPerPhoto: null,
    editedPer100: 25,
    deletedPer100: 25,
  })
})

it('집계식은 0을 평균에 넣고 숫자가 없는 사건은 빼며 분모가 0이면 미판정이다', () => {
  const event = (name: string, properties = {}): SentEvent => ({
    event: name,
    properties: { betaCohort: 'REAL', ...properties },
  })
  expect(new Set(Object.values(betaMetrics([], 'REAL')))).toEqual(new Set([null]))
  expect(
    betaMetrics(
      [
        event('item_added', { durationSeconds: 0 }),
        event('item_added', { durationSeconds: 30 }),
        event('item_added'),
        event('match_chosen'),
        event('match_chosen'),
        event('match_saved'),
        event('photo_applied', { checkedCount: 0 }),
        event('photo_applied', { checkedCount: 3 }),
        ...Array.from({ length: 6 }, () => event('item_edited')),
      ],
      'REAL',
    ),
  ).toEqual({
    averageSeconds: 15,
    candidateSaveRate: 50,
    checkedPerPhoto: 1.5,
    editedPer100: 200,
    deletedPer100: 0,
  })
})

it('집계식은 실제와 모의를 따로 세고 분류가 없는 사건은 어느 쪽에도 넣지 않는다', () => {
  const added = (betaCohort: string | undefined, durationSeconds: number): SentEvent => ({
    event: 'item_added',
    properties: { durationSeconds, ...(betaCohort && { betaCohort }) },
  })
  const events = [added('REAL', 10), added('DEMO', 40), added(undefined, 100), added('REAL', 20)]
  expect(betaMetrics(events, 'REAL').averageSeconds).toBe(15)
  expect(betaMetrics(events, 'DEMO').averageSeconds).toBe(40)
})
