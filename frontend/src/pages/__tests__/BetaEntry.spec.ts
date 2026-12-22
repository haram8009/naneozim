import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createWebHistory, type RouterHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

async function open(path: string, history: RouterHistory = createMemoryHistory()) {
  const router = createAppRouter(history)
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, w: wrapper }
}

function loggedOut() {
  server.use(
    http.get('*/api/me', () =>
      HttpResponse.json(
        {
          code: 'UNAUTHENTICATED',
          message: '로그인이 필요해요.',
        } satisfies components['schemas']['ErrorResponse'],
        { status: 401 },
      ),
    ),
  )
}

function inviteResponds(full: boolean) {
  server.use(
    http.get('*/api/invites/:token', () =>
      HttpResponse.json({
        destination: '제주',
        startDate: '2027-05-03',
        endDate: '2027-05-05',
        full,
        joinedTripId: null,
      } satisfies components['schemas']['InvitePreviewResponse']),
    ),
  )
}

function link(w: VueWrapper, text: string) {
  const found = w.findAll('a').find((a) => a.text() === text)
  if (!found) throw new Error(`'${text}' 링크가 없다`)
  return found
}

describe('베타 첫 방문', () => {
  it('소개에서 여행방 만들기를 누르면 만들기 처음 화면을 연다', async () => {
    loggedOut()
    const { router, w } = await open('/')
    expect(w.get('h1').text()).toBe('여행 짐, 누가 뭘 챙길까요?')
    expect(w.get('header').text()).toContain('BETA')
    await link(w, '여행방 만들기').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
  })

  it('NT80 로그인을 취소하고 만들기로 돌아오면 소개를 거치지 않는다', async () => {
    loggedOut()
    const { router } = await open('/trips/new')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
  })

  it.each([false, true])('초대 링크는 소개보다 미리보기가 먼저다 (정원 마감 %s)', async (full) => {
    loggedOut()
    inviteResponds(full)
    const { router, w } = await open('/invites/abc')
    expect(router.currentRoute.value.fullPath).toBe('/invites/abc')
    expect(w.get('h1').text()).toBe('여행방에 초대받았어요')
    await link(w, '개인정보 처리방침').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/privacy'))
  })

  it('열 수 없는 초대 링크에서도 개인정보 처리방침을 연다', async () => {
    server.use(
      http.get('*/api/invites/:token', () =>
        HttpResponse.json(
          {
            code: 'INVITE_NOT_FOUND',
            message: '열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요.',
          } satisfies components['schemas']['ErrorResponse'],
          { status: 404 },
        ),
      ),
    )
    const { w } = await open('/invites/abc')
    expect(link(w, '개인정보 처리방침').attributes('href')).toBe('/privacy')
  })
})

describe('접속 오류', () => {
  it('다시 시도하면 입구가 보낼 곳을 다시 고른다', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.error()))
    const { router, w } = await open('/')
    expect(w.get('h1').text()).toBe('여행방을 확인하지 못했어요')
    loggedOut()
    await link(w, '다시 시도').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/intro'))
  })

  it('오류 화면을 새로고침해도 입구가 다시 고른다', async () => {
    loggedOut()
    const { router } = await open('/entry-error')
    expect(router.currentRoute.value.fullPath).toBe('/intro')
  })
})

describe('NT53 개인정보 처리방침', () => {
  it('로그인하지 않아도 열리고, 접수처를 정하기 전에는 삭제 요청 안내를 보이지 않는다', async () => {
    loggedOut()
    const { router, w } = await open('/privacy')
    expect(router.currentRoute.value.path).toBe('/privacy')
    expect(w.get('h1').text()).toBe('개인정보 처리방침')
    expect(w.text()).not.toContain('삭제 요청')
    expect(w.text()).not.toContain('미정')
  })

  it('바로 열었으면 뒤로가 사이트 입구로 간다', async () => {
    loggedOut()
    const { router, w } = await open('/privacy')
    await w.get('[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/intro'))
  })

  it.each(['/intro', '/invites/abc', '/trips/tokyoTrip_42/manage'])(
    '%s에서 열고 뒤로 가면 원래 화면의 같은 링크로 포커스가 돌아온다',
    async (path) => {
      inviteResponds(false)
      const { router, w } = await open(path, createWebHistory())
      await vi.waitFor(() => link(w, '개인정보 처리방침'))
      await link(w, '개인정보 처리방침').trigger('click')
      await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/privacy'))
      await flushPromises()
      await w.get('[aria-label="뒤로"]').trigger('click')
      await vi.waitFor(() => {
        expect(router.currentRoute.value.path).toBe(path)
        expect(document.activeElement?.textContent?.trim()).toBe('개인정보 처리방침')
      })
    },
  )
})
