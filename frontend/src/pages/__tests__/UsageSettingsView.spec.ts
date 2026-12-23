import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createWebHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import { collectEvents } from '@/__tests__/collectEvents'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import {
  betaChecked,
  betaConsent,
  configureBeta,
  initBeta,
  setBetaConsent,
  trackBeta,
} from '@/utils/betaEvents'

const ACCOUNT = '/trips/tokyoTrip_42/menu/account'
let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>

afterEach(() => {
  wrapper?.unmount()
  setBetaConsent(false)
  configureBeta('')
  sessionStorage.clear()
  localStorage.clear()
})

async function open(path = '/account/usage') {
  router = createAppRouter(createWebHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}
const row = (w: VueWrapper, text: string) =>
  w.findAll('a, button').find((found) => found.text() === text)

describe('이용 분석 설정', () => {
  it('동의하기 전에 보내는 정보와 보내지 않는 정보를 모두 알리고 아무것도 보내지 않는다', async () => {
    const events = collectEvents(false)
    const w = await open()
    expect(w.get('h1').text()).toBe('이용 분석 설정')
    expect(w.get('h2').text()).toBe('이용 분석에 참여할까요?')
    const text = w.get('main').text()
    expect(text).toContain('동의하지 않아도 모든 기능을 쓸 수 있어요.')
    for (const sent of [
      '직접 사용하거나 화면에서 본 기능의 기록',
      '가명 번호',
      '짐 작성 시간',
      '사진으로 체크한 짐 수',
      '모의 테스트 여행방인지',
      '앱 버전',
      '미국',
    ])
      expect(text).toContain(sent)
    expect(text).toContain('초대 주소, 개인 짐 이름, 입력한 글, 화면 녹화와 전체 클릭 기록')
    expect(row(w, '개인정보 처리방침')!.attributes('href')).toBe('/privacy')
    trackBeta({ name: 'login_start' })
    await flushPromises()
    expect(events).toEqual([])
  })

  it('동의하면 보내기 시작하고, 스위치를 끄면 바로 멈추고 다시 묻는다', async () => {
    const events = collectEvents(false)
    const w = await open()
    await row(w, '동의하기')!.trigger('click')
    await flushPromises()
    expect(betaConsent.value).toBe(true)
    expect(row(w, '동의하기')).toBeUndefined()
    const toggle = w.get('[role="switch"]')
    expect(toggle.attributes('aria-checked')).toBe('true')
    expect(document.activeElement).toBe(toggle.element)
    expect(w.get('main').text()).toContain(
      '스위치를 끄면 이 탭에서는 이후 기록을 전송하지 않아요. 다른 탭에서도 동의했다면 그 탭에서 따로 꺼 주세요.',
    )
    trackBeta({ name: 'login_start' })
    await vi.waitFor(() => expect(events).toEqual(['login_start']))

    await toggle.trigger('click')
    await flushPromises()
    expect(betaConsent.value).toBe(false)
    expect(w.find('[role="switch"]').exists()).toBe(false)
    expect(document.activeElement?.textContent?.trim()).toBe('이용 분석에 참여할까요?')
    trackBeta({ name: 'login_start' })
    await flushPromises()
    expect(events).toHaveLength(1)
  })

  it.each([
    [ACCOUNT, `${ACCOUNT}/usage`],
    ['/account', '/account/usage'],
  ])('%s에서 열어 동의하지 않으면 누른 줄로 돌아온다', async (account, usage) => {
    configureBeta('phc_fixture')
    const w = await open(account)
    await row(w, '이용 분석 설정')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(usage))
    await vi.waitFor(() => expect(row(w, '동의 안 함')).toBeDefined())
    await row(w, '동의 안 함')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(account))
    await vi.waitFor(() =>
      expect(document.activeElement?.textContent?.trim()).toBe('이용 분석 설정'),
    )
    expect(betaConsent.value).toBe(false)
  })

  it('이용 분석이 꺼진 환경에서는 묻지 않고, 내 계정에도 줄을 두지 않는다', async () => {
    server.use(http.get('*/beta-key.txt', () => new HttpResponse(null, { status: 404 })))
    betaChecked.value = false
    const w = await open()
    // 켜졌는지 확인하는 동안에는 보내지 않는다고 말하지 않는다
    expect(w.get('main').text()).toBe('개인정보 처리방침')
    await initBeta()
    await flushPromises()
    expect(w.get('main').text()).toContain('지금은 이용 기록을 보내지 않아요.')
    expect(row(w, '동의하기')).toBeUndefined()
    wrapper!.unmount()
    const account = await open('/account')
    expect(row(account, '이용 분석 설정')).toBeUndefined()
  })
})
