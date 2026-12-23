import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createWebHistory, type Router } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import AppToast from '@/components/molecules/app-toast/AppToast.vue'
import type { components } from '@/api/schema'
import { mockInitialItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

type ErrorResponse = components['schemas']['ErrorResponse']
type InitialItemsResponse = components['schemas']['InitialItemsResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

const HOME = '/trips/tokyoTrip_42'
const GUIDE = `${HOME}/menu/guide`
const IPHONE =
  'Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1'
const ANDROID =
  'Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36'
const KAKAO = `${IPHONE} KAKAOTALK/25.10.0 (INAPP)`
const DESKTOP =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36'

let wrapper: VueWrapper | undefined
const writeText = vi.fn<(text: string) => Promise<void>>()

function device(userAgent: string, { standalone = false } = {}) {
  vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue(userAgent)
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: standalone && query === '(display-mode: standalone)',
  }))
}

beforeEach(() => {
  localStorage.clear()
  writeText.mockReset().mockResolvedValue()
  Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true })
})

afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  vi.mocked(goToLogin).mockClear()
  Reflect.deleteProperty(navigator, 'clipboard')
})

async function mountApp() {
  const router = createAppRouter(createWebHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  return { router, w: wrapper }
}

async function open(path: string) {
  const app = await mountApp()
  await app.router.push(path)
  await app.router.isReady()
  await flushPromises()
  return app
}

/** 참여하거나 방을 만든 직후처럼 홈으로 간다. */
async function arrive(router: Router) {
  await router.push({
    name: 'trip-home',
    params: { tripId: 'tokyoTrip_42' },
    state: { pickInitialItems: true },
    force: true,
  })
  await router.isReady()
  await flushPromises()
}

async function arriveHome() {
  const app = await mountApp()
  await arrive(app.router)
  await vi.waitFor(() => expect(app.w.text()).toContain('도쿄 여행'))
  await flushPromises()
  return app
}

function nothingToPick() {
  server.use(
    http.get('*/api/trips/:tripId/me/initial-items', () =>
      HttpResponse.json({ pending: false, items: [] } satisfies InitialItemsResponse),
    ),
  )
}

function loggedOut() {
  server.use(
    http.get('*/api/me', () =>
      HttpResponse.json(
        { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
        { status: 401 },
      ),
    ),
  )
}

const sheet = (w: VueWrapper) => w.find('[role="dialog"]')
const button = (w: VueWrapper, text: string) => {
  const found = w.findAll('button, a').find((b) => b.text() === text)
  if (!found) throw new Error(`'${text}' 버튼이 없다`)
  return found
}

describe('생성·참여 뒤 설치 안내', () => {
  beforeEach(nothingToPick)

  it('한 번 안내하고, 나중에를 누르면 같은 방에 남아 다시 안내하지 않는다', async () => {
    device(IPHONE)
    const { router, w } = await arriveHome()
    await vi.waitFor(() => expect(sheet(w).text()).toContain('홈 화면에서 바로 열까요?'))
    expect(sheet(w).text()).toContain('아이콘을 누르면 나너짐을 바로 열 수 있어요.')
    expect(sheet(w).text()).toContain('설치 안내는 서비스 안내에서 다시 볼 수 있어요.')
    await button(w, '나중에').trigger('click')
    expect(sheet(w).exists()).toBe(false)
    expect(router.currentRoute.value.fullPath).toBe(HOME)
    await vi.waitFor(() => expect(document.activeElement?.textContent).toBe('여행방 홈'))

    wrapper!.unmount()
    const again = await arriveHome()
    expect(sheet(again.w).exists()).toBe(false)
  })

  it('개인 짐 고르기가 끝난 뒤에 안내한다', async () => {
    device(ANDROID)
    server.use(
      http.get('*/api/trips/:tripId/me/initial-items', () => HttpResponse.json(mockInitialItems)),
    )
    const { w } = await arriveHome()
    await vi.waitFor(() => expect(sheet(w).text()).toContain('내 짐은 무엇을 챙길까요?'))
    expect(w.findAll('[role="dialog"]')).toHaveLength(1)
    await button(w, '선택한 짐으로 설정').trigger('click')
    await vi.waitFor(() => expect(sheet(w).text()).toContain('홈 화면에서 바로 열까요?'))
    await vi.waitFor(() =>
      expect(document.activeElement?.textContent).toBe('홈 화면에서 바로 열까요?'),
    )
  })

  it('도착하자마자 연결이 끊겼으면 다시 연 홈에서 안내하고 표시를 끈다', async () => {
    device(IPHONE)
    server.use(http.get('*/api/trips/:tripId', () => HttpResponse.error(), { once: true }))
    const { router, w } = await mountApp()
    await arrive(router)
    await vi.waitFor(() => expect(w.text()).toContain('인터넷 연결을 확인해 주세요'))
    expect(sheet(w).exists()).toBe(false)
    await button(w, '다시 시도').trigger('click')
    await vi.waitFor(() => expect(sheet(w).text()).toContain('홈 화면에서 바로 열까요?'))
    expect(window.history.state.pickInitialItems).toBe(false)
  })

  it('안내를 여는 동안 뒤 화면과 아래 탭을 막는다', async () => {
    device(IPHONE)
    const { w } = await arriveHome()
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    expect(w.get('main').attributes('inert')).toBeDefined()
    expect(w.get('nav[aria-label="여행방 메뉴"]').attributes('inert')).toBeDefined()
  })

  it.each([
    ['독립 실행 중', ANDROID, true],
    ['컴퓨터', DESKTOP, false],
  ])('%s이면 안내하지 않는다', async (_name, userAgent, standalone) => {
    device(userAgent, { standalone })
    const { w } = await arriveHome()
    expect(sheet(w).exists()).toBe(false)
  })

  it('iOS 홈 화면에서 열었으면 안내하지 않는다', async () => {
    device(IPHONE)
    vi.stubGlobal('navigator', Object.create(navigator, { standalone: { value: true } }))
    const { w } = await arriveHome()
    expect(sheet(w).exists()).toBe(false)
  })

  it('봤다고 기억하지 못하는 브라우저에서는 저절로 띄우지 않는다', async () => {
    device(IPHONE)
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new DOMException('막힘', 'QuotaExceededError')
    })
    const { w } = await arriveHome()
    expect(sheet(w).exists()).toBe(false)
  })

  it('그냥 홈을 열면 안내하지 않는다', async () => {
    device(IPHONE)
    const { w } = await open(HOME)
    expect(w.text()).toContain('도쿄 여행')
    expect(sheet(w).exists()).toBe(false)
  })

  it('설치 방법을 보고 여행방으로 돌아오면 다시 안내하지 않는다', async () => {
    device(IPHONE)
    const { router, w } = await arriveHome()
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await button(w, '설치 방법 보기').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(`${GUIDE}/install`))
    await button(w, '여행방으로').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(HOME))
    await vi.waitFor(() => expect(w.text()).toContain('도쿄 여행'))
    await flushPromises()
    expect(sheet(w).exists()).toBe(false)
  })
})

describe('카카오톡에서 연 설치 안내', () => {
  beforeEach(nothingToPick)

  it('외부 브라우저를 안내하고 지금 여행방의 링크를 복사한다', async () => {
    device(KAKAO)
    const { router, w } = await arriveHome()
    await vi.waitFor(() => expect(sheet(w).text()).toContain('기본 브라우저에서 열어 주세요'))
    expect(sheet(w).text()).toContain('카카오톡 메뉴에서 외부 브라우저로 열거나')
    expect(sheet(w).text()).toContain('아래 링크를 복사해 붙여 넣으세요.')
    await button(w, '여행방 링크 복사').trigger('click')
    await flushPromises()
    expect(writeText).toHaveBeenCalledWith(`${window.location.origin}${HOME}`)
    expect(w.get('[role="status"]').text()).toBe('링크를 복사했어요')
    expect(sheet(w).exists()).toBe(false)
    expect(router.currentRoute.value.fullPath).toBe(HOME)
  })

  it('복사하지 못하면 알리고, 다시 누를 수 있게 열어 둔다', async () => {
    device(KAKAO)
    writeText.mockRejectedValue(new DOMException('막힘', 'NotAllowedError'))
    const { w } = await arriveHome()
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await button(w, '여행방 링크 복사').trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('링크를 복사하지 못했어요. 다시 시도해 주세요.')
    expect(sheet(w).exists()).toBe(true)
  })

  it('닫으면 같은 방에 남고 다시 안내하지 않는다', async () => {
    device(KAKAO)
    const { router, w } = await arriveHome()
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(true))
    await button(w, '나중에').trigger('click')
    expect(router.currentRoute.value.fullPath).toBe(HOME)
    wrapper!.unmount()
    const again = await arriveHome()
    expect(sheet(again.w).exists()).toBe(false)
  })

  it('서비스 안내에서도 외부 브라우저 안내를 열고, 닫으면 누른 줄로 포커스가 돌아온다', async () => {
    device(KAKAO)
    const { w } = await open(GUIDE)
    await button(w, '홈 화면에 추가').trigger('click')
    expect(sheet(w).text()).toContain('기본 브라우저에서 열어 주세요')
    // 복사 실패 토스트가 다시 누를 버튼을 가리지 않는다
    expect(w.getComponent(AppToast).props('aboveTabBar')).toBe(true)
    await button(w, '나중에').trigger('click')
    expect(sheet(w).exists()).toBe(false)
    await vi.waitFor(() =>
      expect(document.activeElement?.textContent?.trim()).toBe('홈 화면에 추가'),
    )
  })
})

describe('설치 방법', () => {
  const steps = (w: VueWrapper) =>
    w.findAll('ol').map((list) => list.findAll('li').map((s) => s.text()))
  // iOS 26의 Safari는 공유 버튼과 '홈 화면에 추가'가 한 번 더 들어가야 보인다(#731)
  const SAFARI = [
    '1단계공유 버튼을 눌러요안 보이면 주소창 옆 점 세 개(⋯)를 눌러요.',
    "2단계홈 화면에 추가를 선택해요안 보이면 아래로 내리거나 '더 보기'를 눌러요.",
    '3단계추가를 눌러요',
  ]
  const CHROME = [
    '1단계오른쪽 위 메뉴를 눌러요',
    '2단계홈 화면에 추가를 선택해요',
    '3단계설치를 눌러요',
  ]

  it.each([
    ['iPhone', IPHONE, ['Safari에서 추가하기'], [SAFARI]],
    ['Android', ANDROID, ['Chrome에서 추가하기'], [CHROME]],
    ['컴퓨터', DESKTOP, ['Safari에서 추가하기', 'Chrome에서 추가하기'], [SAFARI, CHROME]],
  ])('%s에 맞는 순서를 보인다', async (_name, userAgent, titles, expected) => {
    device(userAgent)
    const { w } = await open(`${GUIDE}/install`)
    expect(w.get('h1').text()).toBe('홈 화면에 추가')
    expect(w.findAll('h2').map((h) => h.text())).toEqual(titles)
    expect(steps(w)).toEqual(expected)
    expect(w.text()).toContain('설치하지 않아도 여행방을 이용할 수 있어요.')
  })

  it('데스크톱으로 보이는 iPad에는 Safari 순서를 보인다', async () => {
    device(
      'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 Version/18.5 Safari/605.1.15',
    )
    vi.stubGlobal('navigator', Object.create(navigator, { maxTouchPoints: { value: 5 } }))
    const { w } = await open(`${GUIDE}/install`)
    expect(w.findAll('h2').map((h) => h.text())).toEqual(['Safari에서 추가하기'])
  })

  it('서비스 안내에서 열고 뒤로 가면 누른 줄로 포커스가 돌아온다', async () => {
    device(ANDROID)
    const { router, w } = await open(GUIDE)
    await button(w, '홈 화면에 추가').trigger('click')
    await vi.waitFor(() => expect(w.find('h2').text()).toBe('Chrome에서 추가하기'))
    await w.get('[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => {
      expect(router.currentRoute.value.fullPath).toBe(GUIDE)
      expect(document.activeElement?.textContent?.trim()).toBe('홈 화면에 추가')
    })
  })

  it('이미 홈 화면에서 열었으면 서비스 안내에 설치 줄을 두지 않는다', async () => {
    device(ANDROID, { standalone: true })
    const { w } = await open(GUIDE)
    expect(w.text()).toContain('의견 보내기')
    expect(w.text()).not.toContain('홈 화면에 추가')
  })

  it('NT80a 첫 방문에서 Android 설치 방법만 연다', async () => {
    device(ANDROID)
    loggedOut()
    const { w } = await open('/')
    expect(w.text()).toContain('여행방 만들기')
    await w.get('a[href="/intro/install"]').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('Chrome에서 추가하기'))
    expect(w.text()).not.toContain('Safari에서 추가하기')
  })
})

it('카카오톡 첫 방문에서는 사이트 주소를 복사한다', async () => {
  device(KAKAO)
  loggedOut()
  const { w } = await open('/')
  await button(w, '홈 화면에 추가하기').trigger('click')
  await button(w, '사이트 링크 복사').trigger('click')
  await flushPromises()
  expect(writeText).toHaveBeenCalledWith(window.location.origin + '/')
})

describe('독립 실행에서 다시 로그인', () => {
  it('로그인하지 않았으면 소개에서 로그인하고 사이트 입구로 돌아온다', async () => {
    device(IPHONE, { standalone: true })
    loggedOut()
    const { router, w } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/intro')
    expect(goToLogin).not.toHaveBeenCalled()
    expect(w.text()).not.toContain('홈 화면에 추가하기')
    await button(w, '로그인').trigger('click')
    expect(goToLogin).toHaveBeenCalledWith('/')
  })

  it('로그인에 실패해 돌아오면 다시 로그인할 수 있는 소개를 보인다', async () => {
    device(IPHONE, { standalone: true })
    loggedOut()
    const { router, w } = await open('/?loginError')
    expect(router.currentRoute.value.fullPath).toBe('/intro')
    expect(w.get('[role="status"]').text()).toBe('카카오 로그인에 실패했어요. 다시 시도해 주세요.')
    expect(button(w, '로그인')).toBeDefined()
  })

  it('브라우저의 첫 방문 소개는 그대로 둔다', async () => {
    device(IPHONE)
    loggedOut()
    const { w } = await open('/')
    expect(w.findAll('button').map((b) => b.text())).not.toContain('로그인')
  })
})
