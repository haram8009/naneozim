import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

let router: ReturnType<typeof createAppRouter>

async function openSection() {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] } })
  await router.push('/trips/tokyoTrip_42')
  await router.isReady()
  await flushPromises()
  return wrapper
    .findAll('section')
    .find((s) => s.find('h2').exists() && s.find('h2').text() === '멤버별 준비')!
}

/** 이름 줄(h3)이 `name`인 멤버 카드 링크. */
function cardOf(section: Awaited<ReturnType<typeof openSection>>, name: string) {
  return section.findAll('a').find((a) => a.find('h3').text() === name)!
}

describe('여행방 홈 · 멤버별 준비', () => {
  it('멤버마다 카드를 멤버 순서대로 보이고, 내 카드에 (나)를 붙인다', async () => {
    const section = await openSection()
    const names = section.findAll('h3').map((h) => h.text())
    expect(names).toEqual(['시온 (나)', '하람', '민지', '준호'])
    expect(section.text()).toContain('가방 74% 남음')
    expect(section.text()).toContain('확정함')
  })

  it('가방이 남은 정도를 계산할 수 없는 멤버의 카드에만 가방 여유가 없다', async () => {
    const home = mockTripHome('tokyoTrip_42')
    home.members[3]!.bagRemainingPercent = null
    server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
    const section = await openSection()

    const cards = section.findAll('article')
    expect(cards[3]!.text()).not.toContain('가방')
    expect(cards[0]!.text()).toContain('가방 74% 남음')
  })

  it('다른 멤버의 카드를 누르면 그 멤버의 짐이 열린다', async () => {
    const section = await openSection()
    await cardOf(section, '하람').trigger('click')
    await vi.waitFor(
      () => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/members/2'),
      {
        timeout: 3000,
      },
    )
  })

  it('내 카드를 누르면 내 짐 탭이 열린다', async () => {
    const section = await openSection()
    await cardOf(section, '시온 (나)').trigger('click')
    await vi.waitFor(
      () => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items'),
      {
        timeout: 3000,
      },
    )
  })
})
