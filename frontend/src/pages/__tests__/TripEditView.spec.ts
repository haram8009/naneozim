import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import AppToast from '@/components/molecules/app-toast/AppToast.vue'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

type Home = components['schemas']['TripHomeResponse']
type Update = components['schemas']['UpdateTripRequest']

const HOME = '/trips/tokyoTrip_42'
let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true, now: new Date('2026-12-22T03:00:00Z') })
})
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

function tripIs(trip: Partial<Home['trip']> = {}, isHost = true) {
  const home: Home = mockTripHome('tokyoTrip_42')
  home.me = { memberId: isHost ? 1 : 2, isHost }
  Object.assign(home.trip, {
    destination: '도쿄',
    route: 'INTERNATIONAL',
    startDate: '2027-01-15',
    endDate: '2027-01-18',
    ...trip,
  })
  server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
}

/** 보낸 내용을 모은다. error가 있으면 그 오류로, held가 있으면 그것이 끝난 뒤에 답한다. */
function saves(
  error?: {
    status: number
    code: components['schemas']['ErrorCode']
    message: string
  },
  held?: Promise<void>,
) {
  const sent: Update[] = []
  server.use(
    http.put('*/api/trips/:tripId', async ({ request }) => {
      sent.push((await request.json()) as Update)
      await (held ?? delay(10))
      if (!error) return new HttpResponse(null, { status: 204 })
      const { status, ...body } = error
      return HttpResponse.json(body satisfies components['schemas']['ErrorResponse'], { status })
    }),
  )
  return sent
}

async function open(path = `${HOME}/menu/info/edit`) {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

const pencil = (w: VueWrapper) => w.find('a[aria-label="여행 정보 수정"]')
const destination = (w: VueWrapper) => w.get<HTMLInputElement>('main input[maxlength="20"]')
const save = (w: VueWrapper) => w.findAll('button').find((b) => b.text() === '저장')!
const choose = (w: VueWrapper, label: string) =>
  w
    .findAll('label')
    .find((l) => l.text() === label)!
    .get('input')
    .setValue(true)
const day = (w: VueWrapper, date: string) => w.get(`button[aria-label^="${date}"]`)
const at = (name: string) => vi.waitFor(() => expect(router.currentRoute.value.name).toBe(name))

describe('방 정보의 수정 연필', () => {
  it('방장이 누르면 지금 여행 정보가 채워진 수정 화면을 열고, 뒤로 가면 방 정보로 돌아온다', async () => {
    tripIs()
    const w = await open(`${HOME}/menu/info`)
    await pencil(w).trigger('click')
    await at('trip-edit')
    await vi.waitFor(() => expect(destination(w).element.value).toBe('도쿄'))
    expect(w.get('h1').text()).toBe('여행 정보 수정')
    expect(w.get('main').text()).toContain('1/15')
    expect(w.get('main').text()).toContain('1/18')
    expect(w.get('main').text()).toContain('이미 만든 짐 목록은 그대로 유지돼요.')
    await w.get('[aria-label="뒤로"]').trigger('click')
    await at('trip-info')
  })

  it('NT55 방장이 아니면 연필이 없고, 주소로 열면 방 정보로 보낸다', async () => {
    tripIs({}, false)
    const w = await open(`${HOME}/menu/info`)
    expect(w.get('main').text()).toContain('도쿄 여행')
    expect(pencil(w).exists()).toBe(false)
    await router.push(`${HOME}/menu/info/edit`)
    await at('trip-info')
  })
})

describe('여행 정보 수정', () => {
  it('여행명만 고치면 여행지는 그대로 보낸다', async () => {
    tripIs({ tripName: '졸업 여행' })
    const sent = saves()
    const w = await open()
    const name = w.get<HTMLInputElement>('main input[name="tripName"]')
    expect(name.element.value).toBe('졸업 여행')
    await name.setValue('  ')
    expect(save(w).attributes('disabled')).toBeDefined()
    await name.setValue('가'.repeat(30) + '😀')
    expect(save(w).attributes('disabled')).toBeDefined()
    await name.setValue('가'.repeat(29) + '😀')
    expect(save(w).attributes('disabled')).toBeUndefined()
    await name.setValue('  우리끼리  ')
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent[0]).toMatchObject({ tripName: '우리끼리', destination: '도쿄' })
  })

  it.each([
    [1, '별빛 천문대', 20],
    [1, '바다 위 요트', null],
    [null, '바다 위 요트', 1],
  ] as const)('그림만 바꿔도 저장한다 (%s → %s)', async (coverId, name, expected) => {
    tripIs({ coverId })
    const sent = saves()
    const w = await open()
    const boat = w.get('button[aria-label="바다 위 요트"]')
    expect(boat.attributes('aria-pressed')).toBe(String(coverId === 1))
    await w.get(`button[aria-label="${name}"]`).trigger('click')
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent).toEqual([{ coverId: expected }])
  })

  it('다른 그림을 고른 뒤 원래 그림으로 돌아오면 저장 요청을 보내지 않는다', async () => {
    tripIs({ coverId: 1 })
    const sent = saves()
    const w = await open()
    await w.get('button[aria-label="열기구"]').trigger('click')
    await w.get('button[aria-label="바다 위 요트"]').trigger('click')
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent).toHaveLength(0)
  })

  it('NT55 고친 값을 보내고 알린 뒤 방 정보로 간다', async () => {
    tripIs({ coverId: 3 })
    const sent = saves()
    const w = await open()
    await destination(w).setValue(' 오사카 ')
    await save(w).trigger('click')
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent).toEqual([
      {
        tripName: '도쿄 여행',
        destination: '오사카',
        route: 'INTERNATIONAL',
        startDate: '2027-01-15',
        endDate: '2027-01-18',
      },
    ])
    expect(w.text()).toContain('여행 정보를 고쳤어요.')
  })

  it('NT55 국내·국제를 바꾸면 모두의 확정이 풀린다고 미리 알리고, 되돌리면 알리지 않는다', async () => {
    tripIs()
    const w = await open()
    const notice = '저장하면 반입 기준이 달라져서 모두의 확정이 풀려요.'
    expect(w.text()).not.toContain(notice)
    await choose(w, '국내')
    expect(w.text()).toContain(notice)
    await choose(w, '국제')
    expect(w.text()).not.toContain(notice)
  })

  it('NT55 바꾼 국내·국제를 보낸다', async () => {
    tripIs()
    const sent = saves()
    const w = await open()
    await choose(w, '국내')
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent[0]).toMatchObject({ destination: '도쿄', route: 'DOMESTIC' })
  })

  it.each([
    ['성공', undefined, '여행 정보를 고쳤어요.'],
    [
      '403',
      { status: 403, code: 'FORBIDDEN', message: '방장만 할 수 있어요.' } as const,
      '방장만 할 수 있어요.',
    ],
    [
      '404',
      { status: 404, code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' } as const,
      '여행방을 찾을 수 없어요.',
    ],
  ])('저장하는 사이 화면을 떠났으면 늦은 응답(%s)은 알리기만 한다', async (_, error, text) => {
    tripIs()
    let answer = () => {}
    const sent = saves(error, new Promise<void>((resolve) => (answer = resolve)))
    const w = await open()
    await destination(w).setValue('오사카')
    await save(w).trigger('click')
    await router.push('/trips/new')
    expect(w.text()).not.toContain(text)
    answer()
    await vi.waitFor(() => expect(w.text()).toContain(text))
    await flushPromises()
    expect(sent).toHaveLength(1)
    expect(router.currentRoute.value.path).toBe('/trips/new')
  })

  it('목적지를 비우면 저장할 수 없다', async () => {
    tripIs()
    const w = await open()
    await destination(w).setValue('  ')
    expect(save(w).attributes('disabled')).toBeDefined()
  })

  it('이미 출발한 여행은 출발일을 그대로 두고 종료일을 늘릴 수 있다', async () => {
    tripIs({ startDate: '2026-12-20', endDate: '2026-12-23' })
    const sent = saves()
    const w = await open()
    expect(save(w).attributes('disabled')).toBeUndefined()
    await w.get('button[aria-expanded]').trigger('click')
    expect(day(w, '12월 19일').attributes('disabled')).toBeDefined()
    expect(day(w, '12월 21일').attributes('disabled')).toBeDefined()
    await day(w, '12월 20일').trigger('click')
    await day(w, '12월 26일').trigger('click')
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent[0]).toMatchObject({ startDate: '2026-12-20', endDate: '2026-12-26' })
  })

  it('저장하는 사이 방장이 바뀌었으면(403) 서버 문구를 띄우고 방 정보로 간다', async () => {
    tripIs()
    saves({ status: 403, code: 'FORBIDDEN', message: '방장만 할 수 있어요.' })
    const w = await open()
    await destination(w).setValue('오사카')
    await save(w).trigger('click')
    await at('trip-info')
    expect(w.text()).toContain('방장만 할 수 있어요.')
  })

  it('입력이 거절되면(400) 문구를 띄우고 고친 값을 둔 채 다시 저장할 수 있다', async () => {
    tripIs()
    saves({ status: 400, code: 'INVALID_INPUT', message: '지난 날짜는 출발일로 고를 수 없어요.' })
    const w = await open()
    await destination(w).setValue('오사카')
    await save(w).trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('지난 날짜는 출발일로 고를 수 없어요.'))
    expect(router.currentRoute.value.name).toBe('trip-edit')
    expect(destination(w).element.value).toBe('오사카')
    expect(save(w).attributes('disabled')).toBeUndefined()
  })

  it('로그인이 풀렸으면(401) 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    tripIs()
    saves({ status: 401, code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' })
    const w = await open()
    await destination(w).setValue('오사카')
    await save(w).trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith(`${HOME}/menu/info/edit`))
  })

  it('저장하는 사이 내보내졌으면(404) 서버 문구를 띄우고 내 여행으로 간다', async () => {
    tripIs()
    saves({ status: 404, code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' })
    const w = await open()
    await destination(w).setValue('오사카')
    await save(w).trigger('click')
    await at('trips')
    expect(w.text()).toContain('여행방을 찾을 수 없어요.')
  })

  it('고친 것이 없으면 보내지 않고 방 정보로 간다', async () => {
    tripIs()
    const sent = saves()
    const w = await open()
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent).toEqual([])
    expect(w.text()).not.toContain('여행 정보를 고쳤어요.')
  })

  it('종료일을 고르기 전에는 저장할 수 없고, 바깥을 눌러도 고르던 출발일을 버리지 않는다', async () => {
    tripIs()
    const w = await open()
    await w.get('button[aria-expanded]').trigger('click')
    await day(w, '1월 20일').trigger('click')
    await w.get('h1').trigger('pointerdown')
    expect(w.get('button[aria-expanded]').attributes('aria-expanded')).toBe('true')
    expect(save(w).attributes('disabled')).toBeDefined()
    await day(w, '1월 22일').trigger('click')
    expect(save(w).attributes('disabled')).toBeUndefined()
    expect(w.get('main').text()).toContain('1/20')
  })

  it('지난달에 출발한 여행도 그 달을 열어 종료일을 지난 날로 줄일 수 있다', async () => {
    tripIs({ startDate: '2026-11-28', endDate: '2026-12-25' })
    const sent = saves()
    const w = await open()
    await w.get('button[aria-expanded]').trigger('click')
    await day(w, '11월 28일').trigger('click')
    await w.get('button[aria-label="다음 달"]').trigger('click')
    await day(w, '12월 21일').trigger('click')
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent[0]).toMatchObject({ startDate: '2026-11-28', endDate: '2026-12-21' })
  })

  it('토스트는 [저장]을 가리지 않게 위로 띄운다', async () => {
    tripIs()
    const w = await open()
    expect(w.getComponent(AppToast).props('aboveTabBar')).toBe(true)
  })
})
