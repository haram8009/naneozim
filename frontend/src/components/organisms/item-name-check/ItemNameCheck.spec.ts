import { afterEach, expect, it, vi } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import ItemNameCheck from './ItemNameCheck.vue'

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

it.each(['unmatched', 'chosen'] as const)(
  '%s에서 설정 조회에 실패하면 이름을 보내지 않고 이유를 알린 뒤 재시도한다',
  async (state) => {
    const search = vi.fn(() => HttpResponse.error())
    const disabled: components['schemas']['AiPreferencesResponse'] = {
      textEnabled: null,
      photoAcknowledged: null,
      noticeVersion: { text: 1, photo: 1 },
      available: { text: false, photo: false },
    }
    server.use(
      http.get('*/api/me/ai-preferences', () => HttpResponse.error(), { once: true }),
      http.get('*/api/me/ai-preferences', () => HttpResponse.json(disabled)),
      http.post('*/api/trips/:tripId/catalog-suggestions', search),
    )
    const chosen = state === 'chosen' ? { catalogItemId: 2301, name: '보조배터리' } : null
    const w = mount(ItemNameCheck, {
      props: { tripId: 'okinawaTrip_7', name: '배터리', state, chosen },
      global: { plugins: [createPinia(), createAppRouter(createMemoryHistory())] },
      attachTo: document.body,
    })
    wrapper = w
    w.get('button').element.focus()
    await w.get('button').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('AI 전송 설정'))
    expect(document.activeElement).toBe(w.get('button').element)
    expect(w.text()).not.toContain('비슷한 품목을 찾지 못했어요')
    if (chosen) expect(w.text()).toContain('보조배터리로 확인했어요')

    await w.get('button').trigger('click')
    await vi.waitFor(() => expect(w.find('button').exists()).toBe(false))
    expect(w.text()).not.toContain('AI 전송 설정')
    expect(w.emitted('choose')).toBeUndefined()
    expect(search).not.toHaveBeenCalled()
  },
)
