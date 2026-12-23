import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, type Router } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

const INVITE_URL = 'https://naneozim.example/invites/abc123'

let wrapper: VueWrapper | undefined
let router: Router
const writeText = vi.fn<(text: string) => Promise<void>>()

beforeEach(() => {
  writeText.mockReset().mockResolvedValue()
  Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true })
  server.use(
    http.get('*/api/trips/:tripId/invite', () =>
      HttpResponse.json({
        inviteUrl: INVITE_URL,
      } satisfies components['schemas']['InviteResponse']),
    ),
  )
})

afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
  Reflect.deleteProperty(navigator, 'share')
  Reflect.deleteProperty(navigator, 'clipboard')
})

async function open(path = '/trips/newTrip_0007') {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

function aloneHome() {
  server.use(
    http.get('*/api/trips/:tripId', ({ params }) => {
      const home = mockTripHome(String(params.tripId))
      return HttpResponse.json({ ...home, members: home.members.slice(0, 1) })
    }),
  )
}

function button(w: VueWrapper, name: string) {
  return w.findAll('button').find((b) => b.text() === name || b.attributes('aria-label') === name)
}

describe('여행방 홈 초대', () => {
  it('앱 바에 초대 버튼을 두고, 동행자가 있으면 동행자 초대하기를 두지 않는다', async () => {
    const w = await open()
    expect(button(w, '초대')).toBeDefined()
    expect(button(w, '동행자 초대하기')).toBeUndefined()
  })

  it('나 혼자인 방도 앱 바에만 초대 버튼을 둔다', async () => {
    aloneHome()
    const w = await open()
    expect(w.get('header button').text()).toBe('초대')
    expect(button(w, '동행자 초대하기')).toBeUndefined()
  })

  it('NT05 공유 창이 없는 브라우저에서는 링크를 복사하고 링크를 복사했어요를 띄운다', async () => {
    const w = await open()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(writeText).toHaveBeenCalledWith(INVITE_URL)
    expect(document.body.textContent).toContain('링크를 복사했어요')
  })

  it('NT05 나 혼자인 방에서도 앱 바의 초대로 링크를 복사한다', async () => {
    aloneHome()
    const w = await open()
    await w.get('header button').trigger('click')
    await flushPromises()
    expect(writeText).toHaveBeenCalledWith(INVITE_URL)
  })

  it('NT04 공유 창이 있으면 여행 개요와 링크만 담아 연다', async () => {
    const share = vi.fn<(data: ShareData) => Promise<void>>().mockResolvedValue()
    Object.defineProperty(navigator, 'share', { value: share, configurable: true })
    const w = await open()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(share).toHaveBeenCalledWith({ text: '도쿄 여행 · 12월 13일 – 16일', url: INVITE_URL })
    expect(writeText).not.toHaveBeenCalled()
    expect(document.body.textContent).not.toContain('링크를 복사했어요')
  })

  it('공유 창을 닫으면 복사하지 않고 아무것도 띄우지 않는다', async () => {
    const share = vi
      .fn<(data: ShareData) => Promise<void>>()
      .mockRejectedValue(new DOMException('cancel', 'AbortError'))
    Object.defineProperty(navigator, 'share', { value: share, configurable: true })
    const w = await open()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(writeText).not.toHaveBeenCalled()
    expect(document.body.textContent).not.toContain('링크를 복사했어요')
  })

  it('공유 창을 열 수 없으면 링크를 복사한다', async () => {
    const share = vi
      .fn<(data: ShareData) => Promise<void>>()
      .mockRejectedValue(new DOMException('no', 'NotAllowedError'))
    Object.defineProperty(navigator, 'share', { value: share, configurable: true })
    const w = await open()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(writeText).toHaveBeenCalledWith(INVITE_URL)
    expect(document.body.textContent).toContain('링크를 복사했어요')
  })

  it('복사도 못 하면 다시 시도하라는 토스트를 띄운다', async () => {
    writeText.mockRejectedValue(new DOMException('no', 'NotAllowedError'))
    const w = await open()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(document.body.textContent).toContain('링크를 복사하지 못했어요')
    expect(document.body.textContent).not.toContain('링크를 복사했어요')
  })

  it('초대 링크를 받기 전에 로그인이 풀리면 이 방으로 돌아오게 로그인으로 보낸다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/invite', () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' },
          { status: 401 },
        ),
      ),
    )
    const w = await open()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/newTrip_0007')
    expect(writeText).not.toHaveBeenCalled()
  })

  it('미리 받아 둔 링크가 있으면 누를 때 다시 부르지 않는다', async () => {
    let calls = 0
    server.use(
      http.get('*/api/trips/:tripId/invite', () => {
        calls += 1
        return HttpResponse.json({ inviteUrl: INVITE_URL })
      }),
    )
    const w = await open()
    expect(calls).toBe(1)
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(calls).toBe(1)
    expect(writeText).toHaveBeenCalledWith(INVITE_URL)
  })
  it('미리 받지 못한 링크는 누를 때 받아 두고 다시 누르면 다시 부르지 않는다', async () => {
    let calls = 0
    server.use(
      http.get('*/api/trips/:tripId/invite', () => {
        calls += 1
        if (calls === 1)
          return HttpResponse.json(
            { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
            { status: 500 },
          )
        return HttpResponse.json({ inviteUrl: INVITE_URL })
      }),
    )
    const w = await open()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(calls).toBe(2)
    expect(writeText).toHaveBeenNthCalledWith(2, INVITE_URL)
  })

  it('공유 창이 열려 있는 동안 다시 누르면 무시한다', async () => {
    let close!: () => void
    const share = vi
      .fn<(data: ShareData) => Promise<void>>()
      .mockImplementation(() => new Promise<void>((resolve) => (close = resolve)))
    Object.defineProperty(navigator, 'share', { value: share, configurable: true })
    const w = await open()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(share).toHaveBeenCalledTimes(1)
    expect(writeText).not.toHaveBeenCalled()
    close()
  })

  it('없는 여행방이면 서버 문구를 띄우고 내 여행으로 간다', async () => {
    const notFound = () =>
      HttpResponse.json(
        { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' },
        { status: 404 },
      )
    server.use(http.get('*/api/trips/:tripId/invite', notFound))
    const w = await open()
    server.use(http.get('*/api/trips/:tripId', notFound))
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(document.body.textContent).toContain('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
    expect(writeText).not.toHaveBeenCalled()
  })
  it('링크를 다시 받는 동안 또 누르면 한 번만 부르고 한 번만 복사한다', async () => {
    let calls = 0
    server.use(
      http.get('*/api/trips/:tripId/invite', () => {
        calls += 1
        if (calls === 1)
          return HttpResponse.json(
            { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
            { status: 500 },
          )
        return HttpResponse.json({ inviteUrl: INVITE_URL })
      }),
    )
    const w = await open()
    void button(w, '초대')!.trigger('click')
    void button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(calls).toBe(2)
    expect(writeText).toHaveBeenCalledTimes(1)
  })

  it('누를 때 받은 링크 요청도 실패하면 서버 문구를 띄우고 복사하지 않는다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/invite', () =>
        HttpResponse.json(
          { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
          { status: 500 },
        ),
      ),
    )
    const w = await open()
    await button(w, '초대')!.trigger('click')
    await flushPromises()
    expect(document.body.textContent).toContain('잠시 후 다시 시도해 주세요.')
    expect(writeText).not.toHaveBeenCalled()
  })
})
