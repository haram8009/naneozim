import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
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

/** 보낸 내용을 모은다. error가 있으면 그 오류로 답한다. */
function saves(error?: {
  status: number
  code: components['schemas']['ErrorCode']
  message: string
}) {
  const sent: Update[] = []
  server.use(
    http.put('*/api/trips/:tripId', async ({ request }) => {
      sent.push((await request.json()) as Update)
      await delay(10)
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

  it('방장이 아니면 연필이 없고, 주소로 열면 방 정보로 보낸다', async () => {
    tripIs({}, false)
    const w = await open(`${HOME}/menu/info`)
    expect(w.get('main').text()).toContain('도쿄 여행')
    expect(pencil(w).exists()).toBe(false)
    await router.push(`${HOME}/menu/info/edit`)
    await at('trip-info')
  })
})

describe('여행 정보 수정', () => {
  it('고친 값을 보내고 알린 뒤 방 정보로 간다', async () => {
    tripIs()
    const sent = saves()
    const w = await open()
    await destination(w).setValue(' 오사카 ')
    await save(w).trigger('click')
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent).toEqual([
      {
        destination: '오사카',
        route: 'INTERNATIONAL',
        startDate: '2027-01-15',
        endDate: '2027-01-18',
      },
    ])
    expect(w.text()).toContain('여행 정보를 고쳤어요.')
  })

  it('국내·국제를 바꾸면 모두의 확정이 풀린다고 미리 알리고, 되돌리면 알리지 않는다', async () => {
    tripIs()
    const w = await open()
    const notice = '저장하면 반입 기준이 달라져서 모두의 확정이 풀려요.'
    expect(w.text()).not.toContain(notice)
    await choose(w, '국내')
    expect(w.text()).toContain(notice)
    await choose(w, '국제')
    expect(w.text()).not.toContain(notice)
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
    const day = (date: string) => w.get(`button[aria-label^="${date}"]`)
    expect(day('12월 19일').attributes('disabled')).toBeDefined()
    expect(day('12월 21일').attributes('disabled')).toBeDefined()
    await day('12월 20일').trigger('click')
    await day('12월 26일').trigger('click')
    await save(w).trigger('click')
    await at('trip-info')
    expect(sent[0]).toMatchObject({ startDate: '2026-12-20', endDate: '2026-12-26' })
  })

  it('저장하는 사이 방장이 바뀌었으면(403) 서버 문구를 띄우고 방 정보로 간다', async () => {
    tripIs()
    saves({ status: 403, code: 'FORBIDDEN', message: '방장만 할 수 있어요.' })
    const w = await open()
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
    await save(w).trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith(`${HOME}/menu/info/edit`))
  })
})
