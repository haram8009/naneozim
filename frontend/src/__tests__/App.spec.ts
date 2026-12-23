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
    meResponds({ lastTripId: 'tokyoTrip_42' })
    const { router } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('NT75 참여한 방이 없으면 여행방 만들기 처음 화면을 연다', async () => {
    meResponds({ lastTripId: null })
    const { router } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
  })

  it('NT80 로그인하지 않았으면 서비스 소개에서 만들기를 시작한다', async () => {
    meResponds({ code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' }, 401)
    const before = window.location.href
    const { router, wrapper } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/intro')
    expect(wrapper.get('a[href="/trips/new"]').text()).toBe('여행방 만들기')
    expect(window.location.href).toBe(before)
    expect(wrapper.get('[role="status"]').text()).toBe('')
  })

  it('NT81 로그인 실패로 돌아오면 토스트를 띄우고 주소에서 loginError를 지운다', async () => {
    meResponds({ code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' }, 401)
    const { router, wrapper } = await open('/?loginError')
    expect(wrapper.get('[role="status"]').text()).toBe(
      '카카오 로그인에 실패했어요. 다시 시도해 주세요.',
    )
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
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
    meResponds({ lastTripId: 'tokyoTrip_42' })
    const { router, wrapper } = await open('/?loginError')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
    expect(wrapper.get('[role="status"]').text()).toBe(
      '카카오 로그인에 실패했어요. 다시 시도해 주세요.',
    )
  })

  it('네트워크가 끊기면 토스트로 버튼을 가리지 않고 다시 시도 화면을 연다', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.error()))
    const { router, wrapper } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/entry-error')
    expect(wrapper.get('[role="status"]').text()).toBe('')
  })

  it('내 정보를 못 불러오면 다시 시도 화면을 연다', async () => {
    meResponds({ code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' }, 500)
    const { router, wrapper } = await open('/')
    expect(router.currentRoute.value.fullPath).toBe('/entry-error')
    expect(wrapper.get('[role="status"]').text()).toBe('')
  })

  it('없는 주소는 토스트를 띄우고 진입으로 보내 다시 고른다', async () => {
    meResponds({ lastTripId: null })
    const { router, wrapper } = await open('/no/such/page')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
    expect(wrapper.get('[role="status"]').text()).toBe('열 수 없는 주소예요.')
  })

  it('없는 주소로 들어와도 마지막으로 연 방이 있으면 그 방 홈을 열고 토스트를 띄운다', async () => {
    meResponds({ lastTripId: 'tokyoTrip_42' })
    const { router, wrapper } = await open('/abc')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
    expect(wrapper.get('[role="status"]').text()).toBe('열 수 없는 주소예요.')
  })

  it.each(['/trips/37', '/trips/37/my-items', '/trips/37/my-items/3'])(
    '옛 숫자 주소(%s)는 방을 부르지 않고 없는 주소처럼 토스트를 띄우고 마지막 방 홈을 연다',
    async (path) => {
      meResponds({ lastTripId: 'tokyoTrip_42' })
      const tripRequests: string[] = []
      server.events.on('request:start', ({ request }) => {
        if (new URL(request.url).pathname.startsWith('/api/trips/37'))
          tripRequests.push(request.url)
      })
      const { router, wrapper } = await open(path)
      server.events.removeAllListeners('request:start')
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
      expect(wrapper.get('[role="status"]').text()).toBe('열 수 없는 주소예요.')
      expect(tripRequests).toEqual([])
    },
  )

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
      expect(splash?.querySelector(':scope > p')?.textContent?.trim()).toBe('나너짐')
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
      expect(/\.entry-splash-note\s*\{[^}]*color:\s*(#[0-9a-f]{6})/.exec(style)?.[1]).toBe(
        token('muted'),
      )
      expect(mark!.getAttribute('fill')?.toLowerCase()).toBe(token('brand'))
      expect(strokes.map((path) => path.getAttribute('stroke')?.toLowerCase())).toEqual([
        token('paper'),
        token('sky'),
      ])
    })

    it('JavaScript가 꺼져 있으면 켜 달라고 안내한다', () => {
      expect(splash?.querySelector('noscript')?.textContent?.trim()).toBe(
        'JavaScript를 켜야 쓸 수 있어요.',
      )
    })

    it('홈 화면에 추가하면 브랜드 아이콘과 이름을 쓰고 독립 실행으로 연다', () => {
      expect(doc.querySelector('head link[rel="manifest"]')?.getAttribute('href')).toBe(
        '/manifest.webmanifest',
      )
      const manifest = JSON.parse(
        readFileSync(join(process.cwd(), 'public/manifest.webmanifest'), 'utf8'),
      )
      expect(manifest).toMatchObject({
        name: '나눠, 짐!',
        short_name: '나너짐',
        id: '/',
        display: 'standalone',
        start_url: '/',
        // 로그인 주소(/api/auth/…)와 초대 링크(/invites/…)가 모두 앱 안이어야 카카오에서 앱으로 돌아온다
        scope: '/',
        lang: 'ko',
      })
      // 주소를 박지 않는다. 도메인을 바꿔도 같은 파일을 쓴다(#347)
      expect(JSON.stringify(manifest)).not.toMatch(/https?:/)
      expect(manifest.theme_color).toBe(
        doc.querySelector('meta[name="theme-color"]')?.getAttribute('content'),
      )
      expect(manifest.icons.map((icon: { sizes: string }) => icon.sizes)).toEqual([
        '192x192',
        '512x512',
      ])
      for (const icon of manifest.icons as { src: string; sizes: string }[]) {
        const png = readFileSync(join(process.cwd(), 'public', icon.src))
        expect(`${png.readUInt32BE(16)}x${png.readUInt32BE(20)}`).toBe(icon.sizes)
      }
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
