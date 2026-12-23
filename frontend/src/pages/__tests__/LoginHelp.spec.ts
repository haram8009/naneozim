import { expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { server } from '@/mocks/server'

const help = '로그인이 잘 안 되시나요?'

it.each(['/intro', '/trips/new', '/invites/abc'])(
  '%s에서 비로그인 사용자만 이동 없이 도움말을 열고 닫는다',
  async (path) => {
    for (const guest of [false, true]) {
      if (guest)
        server.use(
          http.get('*/api/me', () =>
            HttpResponse.json(
              { code: 'UNAUTHENTICATED', message: '로그인해 주세요.' },
              { status: 401 },
            ),
          ),
        )
      const router = createAppRouter(createMemoryHistory())
      const w = mount(App, { global: { plugins: [createPinia(), router] } })
      try {
        await router.push(path)
        await flushPromises()
        await vi.waitFor(() => expect(w.text().includes(help)).toBe(guest))
        if (!guest) continue
        // jsdom에는 네이티브 대화 상자의 열기와 닫기가 없다.
        const dialog = w.get('dialog').element as HTMLDialogElement
        dialog.showModal = () => {
          dialog.open = true
        }
        dialog.close = () => {
          dialog.open = false
        }
        await w
          .findAll('button')
          .find((b) => b.text() === help)!
          .trigger('click')
        expect(w.get('dialog[open]').text()).toContain('비공개 릴레이')
        await w.get('dialog button').trigger('click')
        expect(w.find('dialog[open]').exists()).toBe(false)
        expect(router.currentRoute.value.fullPath).toBe(path)
      } finally {
        w.unmount()
      }
    }
  },
)
