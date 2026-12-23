import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { openPage } from '@/router/openPage'

type CreateTripResponse = components['schemas']['CreateTripResponse']
type JoinTripResponse = components['schemas']['JoinTripResponse']

vi.mock('@/router/openPage', () => ({ openPage: vi.fn<(href: string) => void>() }))
// 방은 서버에 생겼는데 여행방 홈의 화면 파일을 받지 못한다(#744).
vi.mock('@/pages/TripHomeView.vue', () => {
  throw new TypeError('Importing a module script failed.')
})

const OFFLINE = '인터넷 연결을 확인해 주세요'
const NEW_TRIP = '/trips/newTrip_0007'

let wrapper: VueWrapper | undefined
// 라우터는 레이아웃과 홈을 함께 부르고 레이아웃부터 기다린다. 레이아웃이 늦으면 홈의 실패를 아직 아무도
// 받지 않아 Vitest가 오류로 센다. 레이아웃을 먼저 불러 둔다.
beforeAll(() => import('@/layouts/TripLayout.vue'))
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2026-12-03T09:00:00+09:00'))
  vi.mocked(openPage).mockClear()
  server.use(http.head('*/', () => HttpResponse.error()))
})
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
})
const reconnect = () => server.use(http.head('*/', () => new HttpResponse(null)))

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await flushPromises()
  return { router, w: wrapper }
}
const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)!
const enabled = (w: VueWrapper, text: string) =>
  vi.waitFor(() => expect(button(w, text).attributes('disabled')).toBeUndefined())
const field = (w: VueWrapper, label: string) =>
  w.get(
    `#${w
      .findAll('label')
      .find((l) => l.text().startsWith(label))!
      .attributes('for')}`,
  )

/** 연결 안내가 뜰 때까지 기다렸다가 뒤로 간다. */
async function leaveNotice(w: VueWrapper) {
  await vi.waitFor(() => expect(w.text()).toContain(OFFLINE))
  await w.get('.fixed [aria-label="뒤로"]').trigger('click')
  await flushPromises()
  expect(w.text()).not.toContain(OFFLINE)
}

describe('방을 만든 뒤 여행방 홈을 열지 못했을 때', () => {
  let posts = 0
  beforeEach(() => {
    posts = 0
    server.use(
      http.post('*/api/trips', () => {
        posts += 1
        return HttpResponse.json({ tripId: 'newTrip_0007' } satisfies CreateTripResponse, {
          status: 201,
        })
      }),
    )
  })

  /** 짐까지 골라 방을 만든다. 홈 파일을 받지 못해 이 화면에 남는다. */
  async function create() {
    const { router, w } = await open('/trips/new')
    await field(w, '여행명').setValue('졸업 여행')
    await field(w, '여행지').setValue('도쿄')
    await w
      .findAll('label')
      .find((l) => l.text() === '국제')!
      .get('input')
      .setValue(true)
    await w.get('button[aria-expanded]').trigger('click')
    for (const day of ['12월 3일 목요일, 오늘', '12월 6일 일요일'])
      await w.get(`button[aria-label="${day}"]`).trigger('click')
    await field(w, '여행방에서 쓸 내 이름').setValue('시온')
    await button(w, '다음').trigger('click')
    await enabled(w, '선택한 짐으로 설정')
    await button(w, '선택한 짐으로 설정').trigger('click')
    return { router, w }
  }

  it('다시 눌러도 방을 또 만들지 않고, 연결되면 만든 방을 연다', async () => {
    const { w } = await create()
    await leaveNotice(w)
    await enabled(w, '선택한 짐으로 설정')
    await button(w, '선택한 짐으로 설정').trigger('click')
    await leaveNotice(w)
    reconnect()
    await button(w, '선택한 짐으로 설정').trigger('click')
    await vi.waitFor(() => expect(openPage).toHaveBeenCalledWith(NEW_TRIP))
    expect(posts).toBe(1)
  })

  it('연결돼 있는데 홈 파일만 없으면(새 배포) 새로 여는 사이 다시 눌러도 또 만들지 않는다', async () => {
    reconnect()
    const { w } = await create()
    await vi.waitFor(() => expect(openPage).toHaveBeenCalledWith(NEW_TRIP))
    await enabled(w, '선택한 짐으로 설정')
    await button(w, '선택한 짐으로 설정').trigger('click')
    await vi.waitFor(() => expect(openPage).toHaveBeenCalledTimes(2))
    expect(posts).toBe(1)
  })

  it('폼으로 돌아가 칸을 비우고 다음을 눌러도 새로 만들지 않고 만든 방으로 간다', async () => {
    const { router, w } = await create()
    await leaveNotice(w)
    router.back()
    await vi.waitFor(() => expect(button(w, '다음')).toBeDefined())
    await field(w, '여행지').setValue('')
    reconnect()
    await enabled(w, '다음')
    await button(w, '다음').trigger('click')
    await vi.waitFor(() => expect(openPage).toHaveBeenCalledWith(NEW_TRIP))
    expect(posts).toBe(1)
  })
})

it('참여한 뒤 여행방 홈을 열지 못했으면, 다시 눌러 참여를 또 보내지 않고 그 방을 연다', async () => {
  let posts = 0
  server.use(
    http.post('*/api/invites/:token/join', () => {
      posts += 1
      return HttpResponse.json(
        { tripId: 'newTrip_0007', memberId: 7, betaCohort: null } satisfies JoinTripResponse,
        { status: 201 },
      )
    }),
  )
  const { w } = await open('/invites/abc/name')
  await w.get('input').setValue('지우')
  await button(w, '참여 완료').trigger('click')
  await leaveNotice(w)
  reconnect()
  await w.get('input').setValue('')
  await enabled(w, '참여 완료')
  await button(w, '참여 완료').trigger('click')
  await vi.waitFor(() => expect(openPage).toHaveBeenCalledWith(NEW_TRIP))
  expect(posts).toBe(1)
})
