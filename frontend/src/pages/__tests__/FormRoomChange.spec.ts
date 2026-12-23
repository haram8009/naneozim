import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { collectEvents } from '@/__tests__/collectEvents'
import { deferred } from '@/__tests__/deferred'
import { mockExpense, mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'
import { configureBeta, setBetaConsent } from '@/utils/betaEvents'

type Schemas = components['schemas']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>
afterEach(() => {
  wrapper?.unmount()
  setBetaConsent(false)
  configureBeta('')
  vi.mocked(goToLogin).mockClear()
})

const TOKYO = '/trips/tokyoTrip_42'
const OSAKA = '/trips/osakaTrip_42'
const GONE = '여행방을 찾을 수 없어요.'

async function open(path: string) {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await go(path)
  return wrapper
}

async function go(path: string) {
  await router.push(path)
  await flushPromises()
}

function button(w: VueWrapper, text: string) {
  const found = w.findAll('button').find((b) => b.text().trim() === text)
  if (!found) throw new Error(`'${text}' 버튼이 없다`)
  return found
}

function field(w: VueWrapper, label: string) {
  const id = w
    .findAll('label')
    .find((l) => l.text() === label)!
    .attributes('for')
  return w.get<HTMLInputElement>(`[id="${id}"]`)
}

const locked = (w: VueWrapper, text: string) => button(w, text).attributes('disabled') !== undefined
/** 열릴 때까지 기다렸다 누른다. 내 짐은 이름을 분석하는 동안 추가를 막는다. */
async function press(w: VueWrapper, text: string) {
  await vi.waitFor(() => expect(locked(w, text)).toBe(false))
  await button(w, text).trigger('click')
}
const toast = (w: VueWrapper) => w.get('[role="status"]').text()
/** 늦게 옮기는 것도 잡는다. */
const settle = async () => {
  await new Promise((resolve) => setTimeout(resolve, 50))
  await flushPromises()
}
const fails = (status: number, code: Schemas['ErrorCode'], message: string) =>
  HttpResponse.json({ code, message }, { status })

/** 첫 요청은 `release`까지 붙잡았다 `first`로 답하고, 그다음 요청은 답하지 않는다. */
function holdFirst(method: 'post' | 'put' | 'patch', path: string, first: () => Response) {
  const requested = deferred()
  const respond = deferred()
  const sent: { url: string; body: unknown }[] = []
  server.use(
    http[method](path, async ({ request }) => {
      sent.push({ url: new URL(request.url).pathname, body: await request.json() })
      if (sent.length > 1) return new Promise<never>(() => {})
      requested.resolve()
      await respond.promise
      return first()
    }),
  )
  return { sent, requested: requested.promise, release: respond.resolve }
}

describe.each([
  { screen: '내 짐', path: 'my-items/new', label: '무엇을 챙기나요?', add: '추가' },
  { screen: '공용 짐', path: 'shared-items/new', label: '무엇을 가져가나요?', add: '공용 짐 추가' },
])('다른 방의 $screen 추가로 바로 옮기면', ({ path, label, add }) => {
  const created = () =>
    HttpResponse.json(
      { ...mockTripHome('tokyoTrip_42').sharedItems[0]!, findings: [] },
      { status: 201 },
    )

  it('적던 이름을 비우고, 앞 방에서 추가 중이었어도 추가할 수 있다', async () => {
    const held = holdFirst('post', '*/api/trips/:tripId/items', created)
    const w = await open(`${TOKYO}/${path}`)
    await field(w, label).setValue('전기포트')
    await press(w, add)
    await held.requested
    await go(`${OSAKA}/${path}`)
    expect(field(w, label).element.value).toBe('')

    await field(w, label).setValue('우산')
    await press(w, add)
    await vi.waitFor(() => expect(held.sent).toHaveLength(2))
    // 앞 방의 늦은 응답이 새 방의 추가 중을 풀거나 화면을 옮기지 않는다.
    held.release()
    await settle()
    expect(locked(w, add)).toBe(true)
    expect(router.currentRoute.value.fullPath).toBe(`${OSAKA}/${path}`)
    expect(held.sent[1]).toMatchObject({
      url: '/api/trips/osakaTrip_42/items',
      body: { name: '우산' },
    })
  })
})

it('다른 방의 공용 짐 추가로 바로 옮기면 앞 방에서 고른 담당자를 남기지 않는다', async () => {
  const held = holdFirst('post', '*/api/trips/:tripId/items', () => HttpResponse.error())
  const w = await open(`${TOKYO}/shared-items/new`)
  await w
    .findAll('label')
    .find((l) => l.text().includes('민지'))!
    .get('input')
    .setValue(true)
  await go(`${OSAKA}/shared-items/new`)
  await field(w, '무엇을 가져가나요?').setValue('우산')
  await press(w, '공용 짐 추가')
  await held.requested
  expect(held.sent[0]!.body).not.toHaveProperty('assigneeMemberId')
})

it('다른 방의 짐 추가로 바로 옮기면 작성 시간을 그 방에서 연 때부터 잰다', async () => {
  const payloads: unknown[] = []
  const events = collectEvents(true, payloads)
  const now = vi.spyOn(performance, 'now').mockReturnValue(0)
  const w = await open(`${TOKYO}/shared-items/new`)
  now.mockReturnValue(600_000)
  await go(`${OSAKA}/shared-items/new`)
  now.mockReturnValue(605_000)
  await field(w, '무엇을 가져가나요?').setValue('우산')
  await press(w, '공용 짐 추가')
  await vi.waitFor(() => expect(events).toContain('item_added'))
  now.mockRestore()
  expect(payloads[events.indexOf('item_added')]).toMatchObject({
    properties: { durationSeconds: 5 },
  })
})

describe('다른 방의 여행 정보 수정으로 바로 옮기면', () => {
  const EDIT = 'menu/info/edit'
  const destination = (w: VueWrapper) => w.get<HTMLInputElement>('main input[maxlength="20"]')

  async function moveWhileSaving(response: () => Response, to = `${OSAKA}/${EDIT}`) {
    server.use(
      http.get<{ tripId: string }>('*/api/trips/:tripId', ({ params }) => {
        const home = mockTripHome('tokyoTrip_42')
        home.trip.id = params.tripId
        home.trip.destination = params.tripId === 'osakaTrip_42' ? '오사카' : '도쿄'
        home.trip.startDate = '2099-01-15'
        home.trip.endDate = '2099-01-18'
        return HttpResponse.json(home)
      }),
    )
    const held = holdFirst('put', '*/api/trips/:tripId', response)
    const w = await open(`${TOKYO}/${EDIT}`)
    await destination(w).setValue('교토')
    await press(w, '저장')
    await held.requested
    await go(to)
    return { w, held }
  }

  it.each([
    ['성공', '여행 정보를 고쳤어요.', () => new HttpResponse(null, { status: 204 })],
    ['403', '방장만 할 수 있어요.', () => fails(403, 'FORBIDDEN', '방장만 할 수 있어요.')],
    ['404', GONE, () => fails(404, 'TRIP_NOT_FOUND', GONE)],
  ])(
    '그 방의 정보로 열어 저장할 수 있고, 앞 방의 늦은 응답(%s)은 알리기만 한다',
    async (_, message, response) => {
      const { w, held } = await moveWhileSaving(response)
      await vi.waitFor(() => expect(destination(w).element.value).toBe('오사카'))
      await destination(w).setValue('고베')
      await press(w, '저장')
      await vi.waitFor(() => expect(held.sent).toHaveLength(2))
      held.release()
      await vi.waitFor(() => expect(w.text()).toContain(message))
      await settle()
      expect(router.currentRoute.value.fullPath).toBe(`${OSAKA}/${EDIT}`)
      expect(destination(w).element.value).toBe('고베')
      expect(locked(w, '저장')).toBe(true)
    },
  )

  it('갔다가 돌아와도 앞 저장의 응답이 고치던 화면을 옮기지 않는다', async () => {
    const { w, held } = await moveWhileSaving(() => new HttpResponse(null, { status: 204 }))
    await go(`${TOKYO}/${EDIT}`)
    await destination(w).setValue('나라')
    held.release()
    await vi.waitFor(() => expect(w.text()).toContain('여행 정보를 고쳤어요.'))
    await settle()
    expect(router.currentRoute.value.fullPath).toBe(`${TOKYO}/${EDIT}`)
    expect(destination(w).element.value).toBe('나라')
  })

  it.each([`${OSAKA}/${EDIT}`, '/trips'])(
    '%s로 떠난 뒤 로그인이 끊겼으면(401) 지금 화면으로 돌아오게 로그인으로 보낸다',
    async (to) => {
      const { held } = await moveWhileSaving(
        () => fails(401, 'UNAUTHENTICATED', '로그인이 필요해요.'),
        to,
      )
      held.release()
      await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledExactlyOnceWith(to))
    },
  )
})

describe('다른 초대의 이름 입력으로 바로 옮기면', () => {
  const name = (w: VueWrapper) => w.get<HTMLInputElement>('main input')

  it('적던 이름을 비우고, 앞 방에서 참여 중이었어도 참여할 수 있다', async () => {
    const held = holdFirst('post', '*/api/invites/:token/join', () =>
      fails(409, 'MEMBER_NAME_DUPLICATE', '이미 쓰고 있는 이름이에요.'),
    )
    const w = await open('/invites/abc/name')
    await name(w).setValue('준호')
    await press(w, '참여 완료')
    await held.requested
    await go('/invites/def/name')
    expect(name(w).element.value).toBe('')
    await name(w).setValue('준호')
    await press(w, '참여 완료')
    await vi.waitFor(() => expect(held.sent).toHaveLength(2))
    held.release()
    await settle()
    expect(locked(w, '참여 완료')).toBe(true)
    expect(w.get('main').text()).not.toContain('이미 쓰고 있는 이름이에요')
    expect(router.currentRoute.value.fullPath).toBe('/invites/def/name')
  })

  it('앞 방에서 거절된 이름을 막지 않는다', async () => {
    server.use(
      http.post('*/api/invites/:token/join', () =>
        fails(409, 'MEMBER_NAME_DUPLICATE', '이미 쓰고 있는 이름이에요.'),
      ),
    )
    const w = await open('/invites/abc/name')
    await name(w).setValue('준호')
    await press(w, '참여 완료')
    await vi.waitFor(() => expect(w.get('main').text()).toContain('이미 쓰고 있는 이름이에요'))
    await go('/invites/def/name')
    await name(w).setValue('준호')
    expect(w.get('main').text()).not.toContain('이미 쓰고 있는 이름이에요')
    expect(locked(w, '참여 완료')).toBe(false)
  })
})

describe('지출을 보내는 동안 다른 방의 경비로 바로 옮기면', () => {
  async function add(w: VueWrapper, title: string) {
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await field(w, '금액').setValue('30000')
    await field(w, '어디에 썼나요?').setValue(title)
    await press(w, '지출 등록')
  }
  async function editLodging(w: VueWrapper) {
    await w
      .findAll('li button')
      .find((b) => b.text().includes('숙소 3박'))!
      .trigger('click')
    await vi.waitFor(() => expect(w.find('[role="dialog"]').exists()).toBe(true))
    await field(w, '금액').setValue('900000')
    await press(w, '저장')
  }

  it.each([
    ['성공', () => HttpResponse.json(mockExpense(4)!, { status: 201 })],
    ['404', () => fails(404, 'TRIP_NOT_FOUND', GONE)],
  ])(
    '그 방의 지출을 등록할 수 있고, 앞 등록의 늦은 응답(%s)이 시트를 닫거나 풀지 않는다',
    async (_, response) => {
      const held = holdFirst('post', '*/api/trips/:tripId/expenses', response)
      const w = await open(`${TOKYO}/expenses`)
      await add(w, '택시')
      await held.requested
      await go(`${OSAKA}/expenses`)
      await add(w, '버스')
      await vi.waitFor(() => expect(held.sent).toHaveLength(2))
      held.release()
      await settle()
      expect(router.currentRoute.value.fullPath).toBe(`${OSAKA}/expenses`)
      expect(field(w, '어디에 썼나요?').element.value).toBe('버스')
      expect(locked(w, '지출 등록')).toBe(true)
    },
  )

  it('갔다가 돌아와 연 시트도 앞 등록의 응답이 닫지 않는다', async () => {
    const held = holdFirst('post', '*/api/trips/:tripId/expenses', () =>
      HttpResponse.json(mockExpense(4)!, { status: 201 }),
    )
    const w = await open(`${TOKYO}/expenses`)
    await add(w, '택시')
    await held.requested
    await go(`${OSAKA}/expenses`)
    await go(`${TOKYO}/expenses`)
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await field(w, '어디에 썼나요?').setValue('버스')
    held.release()
    await settle()
    expect(field(w, '어디에 썼나요?').element.value).toBe('버스')
  })

  it('지출을 고치는 동안 같은 방의 홈으로 떠나도 실패는 지금처럼 알린다', async () => {
    const edit = holdFirst('patch', '*/api/trips/:tripId/expenses/:expenseId', () =>
      fails(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.'),
    )
    const w = await open(`${TOKYO}/expenses`)
    await editLodging(w)
    await edit.requested
    await go(TOKYO)
    edit.release()
    await vi.waitFor(() => expect(toast(w)).toBe('잠시 후 다시 시도해 주세요.'))
    expect(router.currentRoute.value.fullPath).toBe(TOKYO)
  })

  it('앞 방의 지출 수정이 늦게 끝나도 새 방의 등록 중을 풀지 않는다', async () => {
    const edit = holdFirst('patch', '*/api/trips/:tripId/expenses/:expenseId', () =>
      HttpResponse.json(mockExpense(4)!),
    )
    const create = holdFirst('post', '*/api/trips/:tripId/expenses', () => HttpResponse.error())
    const w = await open(`${TOKYO}/expenses`)
    await editLodging(w)
    await edit.requested
    await go(`${OSAKA}/expenses`)
    await add(w, '버스')
    await create.requested
    edit.release()
    await settle()
    expect(field(w, '어디에 썼나요?').element.value).toBe('버스')
    expect(locked(w, '지출 등록')).toBe(true)
  })
})

describe('저장하는 동안 떠난 뒤 없는 여행방(404)이면', () => {
  const places = [OSAKA, `${TOKYO}/my-items`, '/account']
  const gone = () => fails(404, 'TRIP_NOT_FOUND', GONE)

  it.each([...places, `${OSAKA}/my-items/baggage`])(
    '수하물 허용량은 %s에 머무르고 서버 문구만 알린다',
    async (to) => {
      server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(mockMyItems())))
      const held = holdFirst('put', '*/api/trips/:tripId/me/baggage', gone)
      const w = await open(`${TOKYO}/my-items/baggage`)
      await press(w, '저장하기')
      await held.requested
      await go(to)
      held.release()
      await vi.waitFor(() => expect(toast(w)).toBe(GONE))
      await settle()
      expect(router.currentRoute.value.fullPath).toBe(to)
    },
  )

  it.each([...places, `${OSAKA}/menu/members/host`])(
    '방장 넘기기는 %s에 머무르고 서버 문구만 알린다',
    async (to) => {
      const held = holdFirst('put', '*/api/trips/:tripId/host', gone)
      const w = await open(`${TOKYO}/menu/members/host`)
      await w
        .get('main')
        .findAll('label')
        .find((l) => l.text().includes('하람'))!
        .get('input')
        .setValue(true)
      await press(w, '방장 넘기기')
      await press(w, '넘기기')
      await held.requested
      await go(to)
      held.release()
      await vi.waitFor(() => expect(toast(w)).toBe(GONE))
      await settle()
      expect(router.currentRoute.value.fullPath).toBe(to)
    },
  )
})
