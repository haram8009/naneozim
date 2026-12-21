import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import bag from '@/assets/icons/bag.svg'
import dryer from '@/assets/icons/dryer.svg'
import passport from '@/assets/icons/passport.svg'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { createAppRouter } from '@/router'
import { mockMemberItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'
import { deferred } from '@/__tests__/deferred'

type ErrorCode = components['schemas']['ErrorCode']
type MemberItems = components['schemas']['MemberItemsResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

/** 시온(1)이 하람(2)의 짐을 연다. */
async function open(path = '/trips/tokyoTrip_42/members/2') {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function respond(change: Partial<MemberItems>) {
  server.use(
    http.get('*/api/trips/:tripId/members/:memberId/items', () =>
      HttpResponse.json({ ...mockMemberItems('tokyoTrip_42', 2), ...change }),
    ),
  )
}

function fails(status: number, code: ErrorCode, message: string) {
  server.use(
    http.get('*/api/trips/:tripId/members/:memberId/items', () =>
      HttpResponse.json({ code, message }, { status }),
    ),
  )
}

/** 머리글 글자로 묶음을 찾는다. */
function section(w: VueWrapper, title: string) {
  return w.findAll('section').find((s) => s.find('h2').exists() && s.get('h2').text() === title)
}

describe('다른 멤버의 짐', () => {
  it('다른 멤버로 옮기면 불러오는 동안 앞 멤버 이름을 탭 제목에 남기지 않는다', async () => {
    const { router } = await open()
    const gate = deferred()
    server.use(
      http.get('*/api/trips/:tripId/members/:memberId/items', async ({ params }) => {
        await gate.promise
        return HttpResponse.json(mockMemberItems('tokyoTrip_42', Number(params.memberId)))
      }),
    )

    await router.push('/trips/tokyoTrip_42/members/3')
    await flushPromises()
    expect(document.title).toBe('나눠, 짐!')

    gate.resolve()
    await vi.waitFor(() => expect(document.title).toBe('민지님의 짐 · 나눠, 짐!'))
  })

  it('멤버 이름으로 제목을 단다', async () => {
    const { wrapper } = await open()
    expect(wrapper.get('header h1').text()).toBe('하람님의 짐')
    expect(document.title).toBe('하람님의 짐 · 나눠, 짐!')
    expect(wrapper.text()).toContain('하람님이 공개한')
    expect(wrapper.text()).toContain('안 챙긴 필수 짐 말고는 체크한 내용이 보이지 않아요.')
  })

  it('NT17 공개한 짐은 이름과 무게를 보이고 비공개 짐은 무게 합계만 보인다', async () => {
    const { wrapper } = await open()
    const visible = section(wrapper, '공개한 짐 2')!
    expect(visible.findAll('li').map((li) => li.text())).toEqual([
      '헤어드라이어공용 짐 · 0.6 kg',
      '보온병개인 짐 · 0.5 kg',
    ])
    expect(wrapper.text()).toContain('비공개 개인 짐 합계')
    expect(wrapper.text()).toContain('5 kg')
  })

  it('공개한 짐 줄에는 위치와 체크 여부를 보이지 않는다', async () => {
    const { wrapper } = await open()
    const visible = section(wrapper, '공개한 짐 2')!
    for (const word of ['기내', '위탁', '몸에 지님', '챙김']) {
      expect(visible.text()).not.toContain(word)
    }
  })

  it('안 챙긴 필수 짐은 위쪽에 개수와 이름을 보인다', async () => {
    const { wrapper } = await open()
    const required = section(wrapper, '안 챙긴 필수 짐 1')!
    expect(required.text()).toContain('여권')
    expect(required.text()).toContain('필수 짐 · 아직 안 챙겼어요')
  })

  it('짐 줄마다 이름으로 고른 아이콘을 두고, 안 챙긴 필수 짐에만 빨간 느낌표를 붙인다(1122:9241)', async () => {
    const { wrapper } = await open()
    const icon = (li: { find: VueWrapper['find'] }) =>
      li.find('[aria-hidden="true"]').attributes('style') ?? ''
    const required = section(wrapper, '안 챙긴 필수 짐 1')!.get('li')
    expect(icon(required)).toContain(passport)
    expect(required.find('img').exists()).toBe(true)
    const visible = section(wrapper, '공개한 짐 2')!.findAll('li')
    const dryerRow = visible.find((li) => li.text().includes('헤어드라이어'))!
    const bottleRow = visible.find((li) => li.text().includes('보온병'))!
    expect(icon(dryerRow)).toContain(dryer)
    expect(icon(bottleRow)).toContain(bag)
    expect(dryerRow.find('img').exists()).toBe(false)
  })

  it('안 챙긴 필수 짐이 없으면 그 칸이 없다', async () => {
    respond({ uncheckedRequiredItemNames: [] })
    const { wrapper } = await open()
    const titles = wrapper.findAll('section h2').map((h) => h.text())
    expect(titles.some((t) => t.startsWith('안 챙긴 필수 짐'))).toBe(false)
    expect(titles).toContain('공개한 짐 2')
  })

  it('공개한 짐이 없으면 머리글만 두고 비공개 합계는 0 kg이어도 보인다', async () => {
    respond({ sharedItems: [], visibleItems: [], privateWeightG: 0 })
    const { wrapper } = await open()
    const visible = section(wrapper, '공개한 짐 0')!
    expect(visible.findAll('li')).toHaveLength(0)
    expect(wrapper.text()).toContain('비공개 개인 짐 합계')
    expect(wrapper.text()).toContain('0 kg')
  })

  it('무게를 모르는 공개한 짐은 무게 없이 보인다', async () => {
    respond({ sharedItems: [], visibleItems: [{ name: '일기장', quantity: 1, weightG: null }] })
    const { wrapper } = await open()
    expect(section(wrapper, '공개한 짐 1')!.get('li').text()).toBe('일기장개인 짐')
  })

  it('나간 멤버(404 NOT_FOUND)의 주소면 토스트를 띄우고 홈으로 간다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42/members/99')
    expect(wrapper.get('[role="status"]').text()).toBe('멤버를 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
  })

  it('NT08 멤버가 아닌 여행방이면 토스트를 띄우고 사이트 입구로 보낸다', async () => {
    fails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).not.toBe('member-items'))
  })

  it('로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    fails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    await open()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/members/2')
  })

  it('홈과 멤버 짐이 모두 로그인이 끊겼어도 로그인으로 한 번만 보낸다', async () => {
    fails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    server.use(
      http.get('*/api/trips/:tripId', () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' },
          { status: 401 },
        ),
      ),
    )
    await open()
    expect(goToLogin).toHaveBeenCalledTimes(1)
  })

  it('멤버 이름을 못 불러오면 서버 문구를 토스트로 띄운다', async () => {
    server.use(
      http.get('*/api/trips/:tripId', () =>
        HttpResponse.json(
          { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
          { status: 500 },
        ),
      ),
    )
    const { wrapper } = await open()
    expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.')
  })

  it('짐은 왔는데 홈 멤버 목록에 그 멤버가 없으면 나간 멤버처럼 홈으로 간다', async () => {
    const home = mockTripHome('tokyoTrip_42')
    home.members = home.members.filter((m) => m.memberId !== 2)
    server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
    const { router, wrapper } = await open()
    expect(wrapper.get('[role="status"]').text()).toBe('멤버를 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
  })

  it('뒤로를 누르면 홈으로 간다', async () => {
    const { router, wrapper } = await open()
    await wrapper.get('a[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
  })
})
