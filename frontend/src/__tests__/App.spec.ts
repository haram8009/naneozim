import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '../App.vue'
import { createAppRouter } from '../router'
import { server } from '../mocks/server'
import type { components } from '../api/schema'
import { deferred } from './deferred'

type ErrorResponse = components['schemas']['ErrorResponse']

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

async function open(path: string) {
  const pinia = createPinia()
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [pinia, router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function meResponds(body: components['schemas']['MeResponse'] | ErrorResponse, status = 200) {
  server.use(http.get('*/api/me', () => HttpResponse.json(body, { status })))
}

describe('사이트 진입', () => {
  it('NT75 마지막으로 연 방이 있으면 그 방 홈을 연다', async () => {
    meResponds({ lastTripId: 42 })
    const { router } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/trips/42')
  })

  it('NT75 참여한 방이 없으면 여행방 만들기 처음 화면을 연다', async () => {
    meResponds({ lastTripId: null })
    const { router } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
  })

  it('NT80 로그인하지 않았으면 카카오로 보내지 않고 만들기 처음 화면을 연다', async () => {
    meResponds({ code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' }, 401)
    const before = window.location.href
    const { router, wrapper } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
    expect(window.location.href).toBe(before)
    expect(wrapper.get('[role="status"]').text()).toBe('')
  })

  it('NT81 로그인 실패로 돌아오면 토스트를 띄우고 주소에서 loginError를 지운다', async () => {
    meResponds({ code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' }, 401)
    const { router, wrapper } = await open('/?loginError')
    expect(wrapper.get('[role="status"]').text()).toBe(
      '카카오 로그인에 실패했어요. 다시 시도해 주세요.',
    )
    expect(router.currentRoute.value.query).not.toHaveProperty('loginError')
  })

  it('NT81 로그인 실패로 돌아온 뒤 내 정보까지 못 불러와도 로그인 실패 문구를 남긴다', async () => {
    meResponds({ code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' }, 500)
    const { router, wrapper } = await open('/?loginError')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
    expect(wrapper.get('[role="status"]').text()).toBe(
      '카카오 로그인에 실패했어요. 다시 시도해 주세요.',
    )
  })

  it('NT81 로그인 실패로 돌아왔어도 이미 로그인돼 있으면 마지막 방 홈을 열고 토스트를 띄운다', async () => {
    meResponds({ lastTripId: 42 })
    const { router, wrapper } = await open('/?loginError')
    expect(router.currentRoute.value.fullPath).toBe('/trips/42')
    expect(wrapper.get('[role="status"]').text()).toBe(
      '카카오 로그인에 실패했어요. 다시 시도해 주세요.',
    )
  })

  it('네트워크가 끊기면 다시 시도 안내를 띄우고 만들기 처음 화면을 연다', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.error()))
    const { router, wrapper } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
    expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.')
  })

  it('내 정보를 못 불러오면 서버 문구를 토스트로 띄우고 만들기 처음 화면을 연다', async () => {
    meResponds({ code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' }, 500)
    const { router, wrapper } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
    expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.')
  })

  it('없는 주소는 토스트를 띄우고 진입으로 보내 다시 고른다', async () => {
    meResponds({ lastTripId: null })
    const { router, wrapper } = await open('/no/such/page')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
    expect(wrapper.get('[role="status"]').text()).toBe('열 수 없는 주소예요.')
  })

  it('없는 주소로 들어와도 마지막으로 연 방이 있으면 그 방 홈을 열고 토스트를 띄운다', async () => {
    meResponds({ lastTripId: 42 })
    const { router, wrapper } = await open('/abc')
    expect(router.currentRoute.value.fullPath).toBe('/trips/42')
    expect(wrapper.get('[role="status"]').text()).toBe('열 수 없는 주소예요.')
  })

  it('내 정보를 기다리는 동안 흰 화면 대신 로고를 보이고, 응답이 오면 보낼 곳을 연다', async () => {
    const gate = deferred()
    server.use(
      http.get('*/api/me', async () => {
        await gate.promise
        return HttpResponse.json({
          lastTripId: null,
        } satisfies components['schemas']['MeResponse'])
      }),
    )
    const pinia = createPinia()
    const router = createAppRouter(createMemoryHistory())
    wrapper = mount(App, { global: { plugins: [pinia, router] }, attachTo: document.body })
    const navigation = router.push('/')
    await flushPromises()
    expect(wrapper.find('[data-testid="entry-splash"]').text()).toBe('나너짐')

    gate.resolve()
    await navigation
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
    expect(wrapper.find('[data-testid="entry-splash"]').exists()).toBe(false)
  })

  describe('JS를 받는 동안 (index.html)', () => {
    const html = readFileSync(join(process.cwd(), 'index.html'), 'utf8')
    const doc = new DOMParser().parseFromString(html, 'text/html')
    const splash = doc.querySelector('#app [data-testid="entry-splash"]')

    it('같은 로고를 보인다', () => {
      expect(splash?.textContent?.trim()).toBe('나너짐')
      expect(doc.querySelector('#app style')?.textContent).toMatch(/body\s*\{\s*margin:\s*0;/)
    })

    it('로고 색이 테마 토큰과 같다', () => {
      const css = readFileSync(join(process.cwd(), 'src/assets/main.css'), 'utf8')
      const token = (name: string) =>
        new RegExp(`--color-${name}:\\s*(#[0-9a-f]{6});`, 'i').exec(css)?.[1]?.toLowerCase()
      const style = doc.querySelector('#app style')!.textContent!.toLowerCase()
      const rule = (selector: string, prop: string) =>
        new RegExp(`${selector.replace('.', '\\.')}\\s*\\{[^}]*${prop}:\\s*(#[0-9a-f]{6})`).exec(
          style,
        )?.[1]
      const [mark, ...strokes] = [...splash!.querySelectorAll('svg > *')]
      expect(rule('.entry-splash', 'background')).toBe(token('paper'))
      expect(rule('.entry-splash p', 'color')).toBe(token('ink'))
      expect(mark!.getAttribute('fill')?.toLowerCase()).toBe(token('brand'))
      expect(strokes.map((path) => path.getAttribute('stroke')?.toLowerCase())).toEqual([
        token('paper'),
        token('sky'),
      ])
    })

    it('글꼴 CSS를 기다리느라 로고를 늦게 그리지 않는다', () => {
      const blocking = [...doc.querySelectorAll('head link[rel="stylesheet"]')].filter(
        (link) => !link.closest('noscript'),
      )
      expect(blocking.map((link) => link.getAttribute('href'))).toEqual([])
    })
  })

  it('토스트가 없으면 알림 영역을 비워 둔다', async () => {
    meResponds({ lastTripId: null })
    const { wrapper } = await open('/')
    expect(wrapper.get('[role="status"]').text()).toBe('')
  })
})
