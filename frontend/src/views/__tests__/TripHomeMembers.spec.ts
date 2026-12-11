import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { createAppRouter } from '@/router'

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

describe('여행방 홈 · 멤버별 준비', () => {
  it('멤버마다 카드를 멤버 순서대로 보이고, 내 카드에 (나)를 붙인다', async () => {
    const router = createAppRouter(createMemoryHistory())
    wrapper = mount(App, { global: { plugins: [createPinia(), router] } })
    await router.push('/trips/42')
    await router.isReady()
    await flushPromises()

    const section = wrapper
      .findAll('section')
      .find((s) => s.find('h2').exists() && s.find('h2').text() === '멤버별 준비')!
    const names = section.findAll('h3').map((h) => h.text())
    expect(names).toEqual(['시온 (나)', '하람', '민지', '준호'])
    expect(section.text()).toContain('가방 74% 남음')
    expect(section.text()).toContain('확정함')
  })
})
