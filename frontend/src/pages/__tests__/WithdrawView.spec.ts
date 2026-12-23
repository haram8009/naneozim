import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createWebHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { mockMyTrips } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

type MyTrip = components['schemas']['MyTrip']
type ErrorResponse = components['schemas']['ErrorResponse']

const PATH = '/account/withdraw'
const FAILED = '탈퇴하지 못했어요. 잠시 뒤 다시 시도해 주세요.'
let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>

beforeEach(() => vi.useFakeTimers({ shouldAdvanceTime: true }))
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
  window.sessionStorage.clear()
  window.localStorage.clear()
})

async function open(from?: string) {
  // 온 화면은 브라우저 기록(history.state)으로 안다. 메모리 기록에는 없다.
  router = createAppRouter(from ? createWebHistory() : createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  if (from) await router.push(from)
  await router.push(PATH)
  await router.isReady()
  await flushPromises()
  return wrapper
}

const trip = (destination: string, memberCount: number, isHost: boolean): MyTrip => {
  const base = mockMyTrips.trips[0]!
  return { trip: { ...base.trip, destination }, memberCount, isHost }
}
function tripsAre(...trips: MyTrip[]) {
  server.use(
    http.get('*/api/me/trips', () =>
      HttpResponse.json({ trips } satisfies components['schemas']['MyTripsResponse']),
    ),
  )
}

const unauthenticated = () =>
  HttpResponse.json(
    { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
    { status: 401 },
  )
const serverFailed = () =>
  HttpResponse.json({ code: 'INTERNAL_ERROR', message: FAILED } satisfies ErrorResponse, {
    status: 500,
  })
const done = () => new HttpResponse(null, { status: 204 })

/** 탈퇴 요청에 차례로 답한다. 마지막 답은 되풀이한다. 보낸 수를 돌려준다. */
function withdrawResponds(...answers: (() => Response)[]) {
  let calls = 0
  server.use(
    http.delete('*/api/me', async () => {
      const answer = answers[Math.min(calls, answers.length - 1)]!
      calls += 1
      await delay(10)
      return answer()
    }),
  )
  return () => calls
}

const button = (w: VueWrapper, name: string) => w.findAll('button').find((b) => b.text() === name)
const titles = (w: VueWrapper) => w.findAll('main li h3').map((h) => h.text())
async function agreeAndSend(w: VueWrapper) {
  await w.get('input[type="checkbox"]').setValue(true)
  await button(w, '탈퇴하기')!.trigger('click')
}

describe('회원 탈퇴 확인', () => {
  it('NT119 참여 중인 방이 없으면 방에 관한 안내 없이 탈퇴할 수 있다', async () => {
    tripsAre()
    const w = await open()
    expect(titles(w)).toEqual([
      '계정과 보낸 의견을 지워요',
      '함께 쓴 지출은 남아요',
      '직접 쓴 이름은 남을 수 있어요',
      '다시 가입해도 이어지지 않아요',
    ])
    expect(w.get('main').text()).toContain('나간 여행방에서도 금액은 그대로이고')
    withdrawResponds(done)
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.get('h1').text()).toBe('탈퇴했어요'))
  })

  it('일반 멤버에게는 나가는 방 수만 알린다', async () => {
    tripsAre(trip('제주', 3, false), trip('부산', 2, false))
    const w = await open()
    expect(titles(w)).toEqual([
      '여행방 2곳에서 나가요',
      '함께 쓴 지출은 남아요',
      '직접 쓴 이름은 남을 수 있어요',
      '다시 가입해도 이어지지 않아요',
    ])
    expect(w.get('main').text()).toContain('탈퇴하면 정산을 볼 수 없으니 먼저 확인해 주세요.')
  })

  it('방장이 바뀌는 방과 닫히는 방을 이름으로 나눠 알린다', async () => {
    tripsAre(
      trip('제주', 3, true),
      trip('부산', 2, true),
      trip('강릉', 1, true),
      trip('도쿄', 4, false),
    )
    const w = await open()
    expect(titles(w).slice(0, 3)).toEqual([
      '여행방 4곳에서 나가요',
      '제주, 부산 여행방의 방장이 바뀌어요',
      '강릉 여행방이 닫혀요',
    ])
  })

  it('여행방을 불러오기 전에는 확인할 수 없다', async () => {
    server.use(http.get('*/api/me/trips', () => HttpResponse.error()))
    const w = await open()
    expect(titles(w)).toEqual([])
    expect(w.get('input[type="checkbox"]').attributes('disabled')).toBeDefined()
  })

  it('확인했다고 체크해야 [탈퇴하기]가 켜진다', async () => {
    const calls = withdrawResponds(done)
    const w = await open()
    expect(button(w, '탈퇴하기')!.attributes('disabled')).toBeDefined()
    await w.get('input[type="checkbox"]').setValue(true)
    expect(button(w, '탈퇴하기')!.attributes('disabled')).toBeUndefined()
    await w.get('input[type="checkbox"]').setValue(false)
    expect(button(w, '탈퇴하기')!.attributes('disabled')).toBeDefined()
    expect(calls()).toBe(0)
  })

  it.each(['/account', '/trips/tokyoTrip_42/menu/account'])(
    '%s에서 열고 [취소]하면 그 내 계정으로 돌아간다',
    async (from) => {
      const w = await open(from)
      await button(w, '취소')!.trigger('click')
      await vi.waitFor(() => expect(router.currentRoute.value.path).toBe(from))
    },
  )

  it('주소로 바로 열고 [취소]하면 내 계정으로 간다', async () => {
    const w = await open()
    await button(w, '취소')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('account'))
  })
})

describe('회원 탈퇴 보내기', () => {
  it('보내는 동안 버튼과 체크가 잠기고, 두 번 눌러도 한 번만 보내고, 화면을 떠나지 않는다', async () => {
    const calls = withdrawResponds(done)
    const w = await open('/account')
    await w.get('input[type="checkbox"]').setValue(true)
    const send = button(w, '탈퇴하기')!
    void send.trigger('click')
    await send.trigger('click')
    expect(button(w, '탈퇴하는 중…')!.attributes('disabled')).toBeDefined()
    expect(button(w, '취소')!.attributes('disabled')).toBeDefined()
    expect(w.get('input[type="checkbox"]').attributes('disabled')).toBeDefined()
    await router.push('/account')
    expect(router.currentRoute.value.path).toBe(PATH)
    await vi.waitFor(() => expect(w.get('h1').text()).toBe('탈퇴했어요'))
    expect(calls()).toBe(1)
  })

  it('완료 화면이 처리한 때와 지운 것, 남긴 것, 물어볼 곳을 알린다', async () => {
    vi.setSystemTime(new Date('2026-12-24T03:05:00Z'))
    withdrawResponds(done)
    const w = await open('/account')
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.get('h1').text()).toBe('탈퇴했어요'))
    expect(w.text()).toContain('2026년 12월 24일 오후 12:05 기준으로 처리를 마쳤어요')
    expect(w.findAll('h2').map((h) => h.text())).toEqual(['지운 것', '남은 것'])
    const text = w.get('main').text()
    expect(text).toContain('계정과 카카오 사용자 번호')
    expect(text).toContain("'탈퇴한 멤버'의 기록으로 남아요")
    expect(text).toContain('직접 쓴 이름은 지워지지 않아요')
    expect(text).toContain('백업에는 최대 5일')
    expect(text).toContain('접속·오류 기록과 계정의 내부 번호는 30일')
    expect(text).toContain('접속 시각과 IP 주소는 3개월')
    expect(text).toContain('이 화면은 다시 열 수 없으니')
    expect(w.get('a[href^="mailto:"]').text()).toBe('haram8009@gmail.com')
  })

  it('완료하면 이 브라우저에 남은 내용을 지우고, [처음으로]는 첫 방문 소개로 간다', async () => {
    window.sessionStorage.setItem('draft', '쓰던 내용')
    window.localStorage.setItem('naneozim:lastHost:a:1', '1')
    withdrawResponds(done)
    const w = await open('/account')
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.get('h1').text()).toBe('탈퇴했어요'))
    expect(window.sessionStorage.getItem('draft')).toBeNull()
    expect(window.localStorage.getItem('naneozim:lastHost:a:1')).toBeNull()
    expect(w.text()).toContain('카카오 연결도 끊었어요.')
    expect(document.activeElement).toBe(w.get('h1').element)
    server.use(http.get('*/api/me', unauthenticated))
    await button(w, '처음으로')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('intro'))
  })

  it('완료한 뒤 뒤로 가면 내 계정이고, 거기서 여행을 열면 로그인으로 보낸다', async () => {
    withdrawResponds(done)
    const w = await open('/account')
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.get('h1').text()).toBe('탈퇴했어요'))
    server.use(http.get('*/api/me/trips', unauthenticated))
    router.back()
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('account'))
    expect(goToLogin).not.toHaveBeenCalled()
    await router.push('/trips')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips'))
    expect(w.text()).not.toContain('도쿄 여행')
  })

  it('완료 화면의 주소를 바로 열면 입구가 다시 고른다', async () => {
    server.use(http.get('*/api/me', unauthenticated))
    router = createAppRouter(createMemoryHistory())
    await router.push('/account/withdrawn')
    expect(router.currentRoute.value.name).toBe('intro')
  })

  it('실패하면 완료로 보이지 않고, 체크를 둔 채 [다시 시도]할 수 있다', async () => {
    window.sessionStorage.setItem('draft', '쓰던 내용')
    const calls = withdrawResponds(serverFailed, done)
    const w = await open()
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.get('[role="alert"]').text()).toBe(FAILED))
    expect(w.get<HTMLInputElement>('input[type="checkbox"]').element.checked).toBe(true)
    expect(window.sessionStorage.getItem('draft')).toBe('쓰던 내용')
    await button(w, '다시 시도')!.trigger('click')
    await vi.waitFor(() => expect(w.get('h1').text()).toBe('탈퇴했어요'))
    expect(calls()).toBe(2)
  })

  it.each([
    ['연결이 끊긴', () => HttpResponse.error()],
    ['중간 서버가 답한', () => new HttpResponse('Bad Gateway', { status: 502 })],
  ])('NT120 %s 뒤 다시 눌러 401이면 이미 탈퇴한 것으로 본다', async (_name, lost) => {
    withdrawResponds(lost, unauthenticated)
    const w = await open()
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.text()).toContain(FAILED))
    await button(w, '다시 시도')!.trigger('click')
    await vi.waitFor(() => expect(w.get('h1').text()).toBe('탈퇴했어요'))
    expect(goToLogin).not.toHaveBeenCalled()
  })

  it('NT120 첫 요청부터 401이면 완료로 보지 않고 다시 로그인하게 한다', async () => {
    withdrawResponds(unauthenticated)
    const w = await open()
    await agreeAndSend(w)
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith(PATH))
    expect(w.text()).not.toContain('탈퇴했어요')
  })

  it('NT120 서버가 실패했다고 답한 뒤의 401도 완료로 보지 않는다', async () => {
    withdrawResponds(serverFailed, unauthenticated)
    const w = await open()
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.text()).toContain(FAILED))
    await button(w, '다시 시도')!.trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith(PATH))
    expect(w.text()).not.toContain('탈퇴했어요')
  })

  it('서버가 거부하면(403) 서버 문구로 할 일을 알린다', async () => {
    const message = '페이지를 새로 고친 뒤 다시 시도해 주세요.'
    withdrawResponds(() =>
      HttpResponse.json({ code: 'FORBIDDEN', message } satisfies ErrorResponse, { status: 403 }),
    )
    const w = await open()
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.get('[role="alert"]').text()).toBe(message))
  })

  it('서버가 실패했다고 답하면 여행방을 다시 불러 바뀐 영향을 보인다', async () => {
    tripsAre(trip('제주', 2, true))
    withdrawResponds(serverFailed)
    const w = await open()
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.text()).toContain(FAILED))
    expect(w.text()).toContain('제주 여행방의 방장이 바뀌어요')
    tripsAre(trip('제주', 1, true))
    await vi.advanceTimersByTimeAsync(5000)
    await vi.waitFor(() => expect(w.text()).toContain('제주 여행방이 닫혀요'))
  })

  it('응답을 받지 못한 뒤에는 여행방을 다시 부르지 않아 로그인으로 보내지 않는다', async () => {
    withdrawResponds(() => HttpResponse.error())
    const w = await open()
    await agreeAndSend(w)
    await vi.waitFor(() => expect(w.text()).toContain(FAILED))
    server.use(http.get('*/api/me/trips', unauthenticated))
    await vi.advanceTimersByTimeAsync(11000)
    document.dispatchEvent(new Event('visibilitychange'))
    await flushPromises()
    await vi.advanceTimersByTimeAsync(100)
    expect(goToLogin).not.toHaveBeenCalled()
    expect(button(w, '다시 시도')).toBeDefined()
  })
})
