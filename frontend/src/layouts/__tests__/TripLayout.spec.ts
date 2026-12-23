import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import AppToast from '@/components/molecules/app-toast/AppToast.vue'
import { createAppRouter } from '@/router'

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await flushPromises()
  return { router, wrapper }
}

function tabs(w: VueWrapper) {
  return w.get('nav[aria-label="여행방 메뉴"]').findAll('a')
}

describe('여행방 아래 탭', () => {
  it('여행방 / 내 짐 / 경비 / 내 정보로 가는 탭이 있다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42')
    expect(tabs(wrapper).map((a) => a.text())).toEqual(['여행방', '내 짐', '경비', '내 정보'])
    expect(tabs(wrapper).map((a) => a.attributes('href'))).toEqual([
      '/trips/tokyoTrip_42',
      '/trips/tokyoTrip_42/my-items',
      '/trips/tokyoTrip_42/expenses',
      '/trips/tokyoTrip_42/my-info',
    ])
  })

  it('지금 화면의 탭만 현재 화면으로 표시한다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42/my-items')
    expect(tabs(wrapper).map((a) => a.attributes('aria-current'))).toEqual([
      undefined,
      'page',
      undefined,
      undefined,
    ])
  })

  it('탭을 누르면 그 화면으로 간다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42')
    await tabs(wrapper)[2]!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('expenses'))
  })

  it('여행방 만들기처럼 여행방 밖 화면에는 탭이 없다', async () => {
    const { wrapper } = await open('/trips/new')
    expect(wrapper.find('nav[aria-label="여행방 메뉴"]').exists()).toBe(false)
  })

  it('탭이 있는 화면에서는 토스트를 탭 위로 올리고, 밖에서는 화면 아래에 둔다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42/my-items')
    expect(wrapper.getComponent(AppToast).props('aboveTabBar')).toBe(true)
    await router.push('/trips/new')
    await flushPromises()
    expect(wrapper.getComponent(AppToast).props('aboveTabBar')).toBe(false)
  })
})
