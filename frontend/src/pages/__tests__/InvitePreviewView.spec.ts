import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { deferred } from '@/__tests__/deferred'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

type InvitePreviewResponse = components['schemas']['InvitePreviewResponse']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2026-12-10T09:00:00+09:00'))
})
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

async function open(path = '/invites/abc') {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, w: wrapper }
}

function previewResponds(preview: Partial<InvitePreviewResponse>) {
  server.use(
    http.get('*/api/invites/:token', () =>
      HttpResponse.json({
        destination: '도쿄',
        startDate: '2026-12-13',
        endDate: '2026-12-16',
        full: false,
        joinedTripId: null,
        ...preview,
      } satisfies InvitePreviewResponse),
    ),
  )
}

const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)

describe('초대 미리보기 (S3, Figma 1122:6316)', () => {
  it('NT07 목적지·출발일·종료일과 D-day만 보이고 여행 참여를 누를 수 있다', async () => {
    previewResponds({})
    const { w } = await open()
    expect(w.text()).toContain('여행방에 초대받았어요')
    expect(w.text()).toContain('도쿄 여행')
    expect(w.text()).toContain('12월 13일 – 16일')
    expect(w.text()).toContain('D-3')
    expect(w.text()).toContain('카카오 로그인 후 이름을 정해요')
    expect(w.text()).not.toMatch(/\d+명/)
    expect(button(w, '여행 참여')!.attributes('disabled')).toBeUndefined()
  })

  it('불러오는 동안은 비워 둔다', async () => {
    server.use(http.get('*/api/invites/:token', () => delay('infinite')))
    const { w } = await open()
    expect(w.text()).not.toContain('여행방에 초대받았어요')
    expect(button(w, '여행 참여')).toBeUndefined()
  })

  it('인원이 가득 찬 방이면 안내를 보이고 여행 참여를 잠근다 (Figma 1122:6368)', async () => {
    previewResponds({ full: true })
    const { w } = await open()
    expect(w.text()).toContain('인원이 가득 찼어요')
    expect(w.text()).toContain('한 여행방에는 6명까지 참여할 수 있어요.')
    expect(button(w, '여행 참여')!.attributes('disabled')).toBeDefined()
  })

  it('NT12 이미 참여한 방이면 이름을 묻지 않고 그 방 홈을 연다', async () => {
    previewResponds({ joinedTripId: 'tokyoTrip_42' })
    const { router } = await open()
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
  })

  it('NT06 열 수 없는 링크면 안내와 메인 화면으로 가기를 보인다 (Figma 1122:6420)', async () => {
    server.use(
      http.get('*/api/invites/:token', () =>
        HttpResponse.json(
          {
            code: 'INVITE_NOT_FOUND',
            message: '열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요.',
          } satisfies ErrorResponse,
          { status: 404 },
        ),
      ),
    )
    const { router, w } = await open()
    expect(w.text()).toContain('열 수 없는 초대 링크예요')
    expect(w.text()).toContain('방장에게 새 링크를 요청하세요.')
    expect(w.text()).not.toContain('여행 참여')

    await button(w, '메인 화면으로 가기')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
  })

  it('그 밖의 오류면 서버 문구를 토스트로 띄운다', async () => {
    server.use(
      http.get('*/api/invites/:token', () =>
        HttpResponse.json(
          {
            code: 'INTERNAL_ERROR',
            message: '잠시 후 다시 시도해 주세요.',
          } satisfies ErrorResponse,
          { status: 500 },
        ),
      ),
    )
    const { w } = await open()
    expect(w.text()).toContain('잠시 후 다시 시도해 주세요.')
    expect(w.text()).not.toContain('열 수 없는 초대 링크예요')
  })

  it('다른 초대 링크로 바로 옮기면 앞 링크의 늦은 응답을 버린다', async () => {
    const slowA = deferred()
    server.use(
      http.get('*/api/invites/:token', async ({ params }) => {
        if (params.token === 'a') await slowA.promise
        return HttpResponse.json({
          destination: params.token === 'a' ? '오사카' : '도쿄',
          startDate: '2026-12-13',
          endDate: '2026-12-16',
          full: false,
          joinedTripId: null,
        } satisfies InvitePreviewResponse)
      }),
    )
    const { router, w } = await open('/invites/a')
    await router.push('/invites/b')
    await flushPromises()
    slowA.resolve()
    await flushPromises()
    expect(w.text()).toContain('도쿄 여행')
    expect(w.text()).not.toContain('오사카')
  })

  it('개인정보 처리방침을 누르면 준비 중 화면을 연다 (log 12/13)', async () => {
    previewResponds({})
    const { router, w } = await open()
    const link = w.findAll('a').find((a) => a.text() === '개인정보 처리방침')!
    await link.trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('준비 중이에요'))
    expect(router.currentRoute.value.path).toBe('/privacy')
  })

  it('로그인했으면 여행 참여를 누를 때 이름 입력으로 간다', async () => {
    previewResponds({})
    const { router, w } = await open()
    await button(w, '여행 참여')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/invites/abc/name'))
    expect(goToLogin).not.toHaveBeenCalled()
  })

  it('로그인하지 않았으면 여행 참여를 누를 때 이름 입력으로 돌아오게 카카오 로그인으로 보낸다', async () => {
    previewResponds({})
    server.use(
      http.get('*/api/me', () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
          { status: 401 },
        ),
      ),
    )
    const { w } = await open()
    await button(w, '여행 참여')!.trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/invites/abc/name'))
  })
})
