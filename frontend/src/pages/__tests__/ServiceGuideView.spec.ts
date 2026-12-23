import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createWebHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type FeedbackBody = components['schemas']['CreateFeedbackRequest']
type FeedbackResponse = components['schemas']['FeedbackResponse']

const HOME = '/trips/tokyoTrip_42'
const MY_INFO = `${HOME}/my-info`
const GUIDE = `${HOME}/menu/guide`
let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>

beforeEach(() => sessionStorage.clear())
afterEach(() => wrapper?.unmount())

async function open(path = GUIDE) {
  router = createAppRouter(createWebHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

const link = (w: VueWrapper, text: string) => w.findAll('a').find((a) => a.text().trim() === text)!

/** 주소와 머리글이 모두 바뀔 때까지 기다린다. */
const arrive = (path: string, title: string) =>
  vi.waitFor(() => {
    expect(router.currentRoute.value.fullPath).toBe(path)
    expect(wrapper!.get('h1').text()).toBe(title)
  })

const focused = () => document.activeElement?.textContent?.trim()

/** 줄 이름, 여는 주소, 그 화면에서 돌아오는 버튼. */
const ROWS = [
  ['나너짐 소개', `${GUIDE}/intro`, '뒤로'],
  ['홈 화면에 추가', `${GUIDE}/install`, '뒤로'],
  ['의견 보내기', '/feedback', '닫기'],
  ['개인정보 처리방침', '/privacy', '뒤로'],
] as const

describe('서비스 안내 (#496, Figma 1471:57900)', () => {
  it('확정 화면의 순서대로 네 줄만 보인다', async () => {
    const w = await open()
    expect(w.get('h1').text()).toBe('서비스 안내')
    expect(w.findAll('main a').map((a) => a.text())).toEqual(ROWS.map(([row]) => row))
    expect(w.text()).not.toContain('돌아가기')
  })

  it.each(ROWS)("'%s'에서 돌아오면 누른 줄로 포커스가 온다", async (row, path, back) => {
    const w = await open()
    await link(w, row).trigger('click')
    await arrive(path, row)
    await w.get(`[aria-label="${back}"]`).trigger('click')
    await arrive(GUIDE, '서비스 안내')
    await vi.waitFor(() => expect(focused()).toBe(row))
  })

  it('뒤로 가면 기록을 쌓지 않고 내 정보의 같은 줄로 포커스가 돌아온다', async () => {
    const w = await open(MY_INFO)
    await link(w, '서비스 안내').trigger('click')
    await arrive(GUIDE, '서비스 안내')
    const length = window.history.length
    await w.get('[aria-label="뒤로"]').trigger('click')
    await arrive(MY_INFO, '내 정보')
    await vi.waitFor(() => expect(focused()).toBe('서비스 안내'))
    expect(window.history.length).toBe(length)
  })

  it.each([
    [GUIDE, MY_INFO, '내 정보'],
    [`${GUIDE}/intro`, GUIDE, '서비스 안내'],
  ])('%s를 바로 열었으면 뒤로가 앞 화면으로 바꿔 연다', async (path, to, title) => {
    window.history.replaceState(null, '')
    const w = await open(path)
    window.history.replaceState({ ...window.history.state, back: null }, '')
    await w.get('[aria-label="뒤로"]').trigger('click')
    await arrive(to, title)
    expect(document.title).toContain(title)
  })

  it('의견을 보내면 서비스 안내로 돌아와 알리고 누른 줄로 포커스가 온다', async () => {
    const screens: unknown[] = []
    server.use(
      http.post<never, FeedbackBody>('*/api/feedback', async ({ request }) => {
        screens.push((await request.json()).screen)
        return HttpResponse.json({ id: 1 } satisfies FeedbackResponse, { status: 201 })
      }),
    )
    const w = await open()
    await link(w, '의견 보내기').trigger('click')
    await vi.waitFor(() => expect(w.find('textarea').exists()).toBe(true))
    await w.get('input[value="BUG"]').setValue()
    await w.get('textarea').setValue('목록이 맨 위로 올라가요.')
    await w.get('form').trigger('submit')
    await arrive(GUIDE, '서비스 안내')
    expect(w.get('[role="status"]').text()).toBe('의견을 보냈어요. 고마워요.')
    await vi.waitFor(() => expect(focused()).toBe('의견 보내기'))
    expect(screens).toEqual(['trip-guide'])
  })

  it('방 안의 나너짐 소개에는 만들기와 동의 문구를 두지 않는다', async () => {
    const w = await open(`${GUIDE}/intro`)
    expect(w.get('h1').text()).toBe('나너짐 소개')
    expect(w.text()).toContain('여행 짐, 누가 뭘 챙길까요?')
    expect(w.text()).not.toMatch(/여행방 만들기|동의|돌아가기|홈 화면에 추가/)
  })
})
