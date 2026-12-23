import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { configureBeta, setBetaConsent, trackBeta } from '@/utils/betaEvents'
import App from '@/App.vue'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type ErrorResponse = components['schemas']['ErrorResponse']

const PATH = '/trips/tokyoTrip_42/menu/account'
let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>
afterEach(() => {
  setBetaConsent(false)
  configureBeta('')
  wrapper?.unmount()
  window.sessionStorage.clear()
})

async function open(path = PATH) {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

const unauthenticated = () =>
  HttpResponse.json(
    { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
    { status: 401 },
  )

/** 로그아웃을 받으면 그 뒤로 /me가 401이 된다. */
function logoutResponds(respond: () => HttpResponse<ErrorResponse | null> | Response) {
  let calls = 0
  server.use(
    http.post('*/api/auth/logout', async () => {
      calls += 1
      await delay(10)
      server.use(http.get('*/api/me', unauthenticated))
      return respond()
    }),
  )
  return () => calls
}

const logoutRow = (w: VueWrapper) => w.findAll('button').find((b) => b.text() === '로그아웃')!

describe('내 계정', () => {
  it('분석 스위치를 켠 동안에만 허용한 요청 한 건을 보낸다', async () => {
    const requests: string[] = []
    server.use(
      http.post('https://us.i.posthog.com/i/v0/e/', async ({ request }) => {
        requests.push(await request.text())
        return new HttpResponse(null, { status: 204 })
      }),
    )
    configureBeta('phc_fixture')
    const w = await open('/account')
    const toggle = w.get('[role="switch"]')
    expect(toggle.attributes('aria-checked')).toBe('false')
    trackBeta({ name: 'invite_view' })
    await toggle.trigger('click')
    trackBeta({ name: 'match_chosen', tripId: 'tokyoTrip_42' })
    await vi.waitFor(() => expect(requests).toHaveLength(1))
    await toggle.trigger('click')
    trackBeta({ name: 'feedback_saved' })
    await flushPromises()
    expect(requests).toHaveLength(1)
    expect(JSON.parse(requests[0]!)).toMatchObject({ event: 'match_chosen' })
    expect(sessionStorage.getItem('beta-session')).toBeNull()
  })

  it.each([PATH, '/account'])("%s의 '회원 탈퇴'로 탈퇴 확인을 연다", async (path) => {
    const w = await open(path)
    await w
      .findAll('a')
      .find((a) => a.text() === '회원 탈퇴')!
      .trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('withdraw'))
  })

  it.each([
    [PATH, 'my-ai-settings'],
    ['/account', 'ai-settings'],
  ])("%s의 'AI 전송 설정'으로 설정을 열고, 돌아오면 그 줄에 포커스를 둔다", async (path, name) => {
    const w = await open(path)
    const row = () => w.findAll('a').find((a) => a.text() === 'AI 전송 설정')!
    await row().trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe(name))
    router.back()
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe(path))
    await flushPromises()
    expect(document.activeElement?.textContent).toContain('AI 전송 설정')
  })

  it('이용 분석에 참여하기 전에 보내는 정보를 모두 알린다', async () => {
    configureBeta('phc_fixture')
    const w = await open()
    expect(w.text()).toContain(
      '가명 번호와 이용한 기능, 짐 작성 시간, 사진으로 체크한 짐 수를 미국 PostHog로 보내요.',
    )
  })

  it('방 밖에서 연 내 계정의 뒤로는 내 여행으로 간다', async () => {
    const w = await open('/account')
    await w.get('[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it.each([PATH, '/account'])('%s에서 본인의 카카오계정 이메일을 표시한다', async (path) => {
    const email = 'traveler@example.com'
    server.use(http.get('*/api/me', () => HttpResponse.json({ lastTripId: null, email })))
    const w = await open(path)
    await vi.waitFor(() => expect(w.text()).toContain(email))
    expect(w.text()).toContain('카카오계정')
    expect(w.find('a[href="/privacy"]').exists()).toBe(false)
  })

  it('이메일이 없으면 미제공 안내를 보이고 계정 메뉴는 유지한다', async () => {
    const w = await open('/account')
    await vi.waitFor(() => expect(w.text()).toContain('카카오에서 이메일을 제공하지 않았어요.'))
    expect(logoutRow(w)).toBeDefined()
  })

  it('계정 조회 실패를 미제공과 구분하고 로그아웃할 수 있다', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.error()))
    const w = await open()
    await vi.waitFor(() => expect(w.text()).toContain('이메일을 불러오지 못했어요.'))
    expect(logoutRow(w).attributes('disabled')).toBeUndefined()
  })

  it('내 계정에는 AI 전송 설정, 로그아웃, 회원 탈퇴가 보인다', async () => {
    const w = await open()
    expect(w.get('h1').text()).toBe('내 계정')
    expect(
      w
        .get('main')
        .findAll('a, button')
        .map((row) => row.text()),
    ).toEqual(['AI 전송 설정', '로그아웃', '회원 탈퇴'])
  })

  it.each([
    ['로그아웃하면', () => new HttpResponse(null, { status: 204 })],
    ['이미 로그아웃된 상태(401)여도', unauthenticated],
  ])('%s 쓰던 내용을 지우고 첫 화면으로 간다', async (_name, respond) => {
    window.sessionStorage.setItem('draft', '쓰던 내용')
    logoutResponds(respond)
    const w = await open()
    await logoutRow(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('intro'))
    expect(w.text()).toContain('로그아웃했어요.')
    expect(window.sessionStorage.getItem('draft')).toBeNull()
  })

  it('두 번 눌러도 한 번만 보낸다', async () => {
    const calls = logoutResponds(() => new HttpResponse(null, { status: 204 }))
    const w = await open()
    void logoutRow(w).trigger('click')
    void logoutRow(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('intro'))
    expect(calls()).toBe(1)
  })

  it('보내는 동안 로그아웃 줄이 잠긴 것으로 보이고, 실패하면 풀린다', async () => {
    server.use(
      http.post('*/api/auth/logout', async () => {
        await delay(10)
        return HttpResponse.error()
      }),
    )
    const w = await open()
    await logoutRow(w).trigger('click')
    expect(logoutRow(w).attributes('aria-disabled')).toBe('true')
    await vi.waitFor(() => expect(logoutRow(w).attributes('aria-disabled')).toBe('false'))
  })

  it('로그아웃하지 못하면 화면에 남아 알리고 다시 누를 수 있다', async () => {
    window.sessionStorage.setItem('draft', '쓰던 내용')
    server.use(http.post('*/api/auth/logout', () => HttpResponse.error()))
    const w = await open()
    await logoutRow(w).trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('잠시 후 다시 시도해 주세요.'))
    expect(router.currentRoute.value.name).toBe('my-account')
    expect(window.sessionStorage.getItem('draft')).toBe('쓰던 내용')
    logoutResponds(() => new HttpResponse(null, { status: 204 }))
    await logoutRow(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('intro'))
  })
})
