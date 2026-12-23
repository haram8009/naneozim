import { afterEach, expect, it } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockTripHome, mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'

let app: VueWrapper
afterEach(() => app.unmount())
const path = '*/api/trips/:tripId/distribution/apply'
async function click(label: string) {
  const button = app.findAll('button').find((b) => b.text() === label)
  await button!.trigger('click')
  await flushPromises()
}
async function open(id = 'autoTrip_271') {
  const router = createAppRouter(createMemoryHistory())
  app = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push('/trips/' + id)
  await flushPromises()
  await click('자동 분배하기')
}
const dialog = () => app.get('[role="dialog"]').text()

it('미확정 멤버와 무게가 없는 공용 짐을 안내한다', async () => {
  const home = mockTripHome('tokyoTrip_42')
  home.sharedItems[0]!.weightG = null
  server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
  await open('tokyoTrip_42')
  expect(dialog()).toContain('하람')
  expect(dialog()).toContain('멀티탭')
  expect(dialog()).not.toContain('이대로 나누기')
})
it.each([409, 410])('%i이면 이전 안을 버리고 다시 계산한다', async (status) => {
  const code = status === 409 ? 'DISTRIBUTION_CONFLICT' : 'DISTRIBUTION_EXPIRED'
  const error = { code, message: '다시 계산해 주세요.' }
  server.use(http.post(path, () => HttpResponse.json(error, { status })))
  await open()
  expect(dialog()).toContain('멀티탭')
  expect(dialog()).toContain('5 kg → 5.4 kg')
  await click('이대로 나누기')
  expect(dialog()).not.toContain('이대로 나누기')
  await click('다시 계산')
  expect(dialog()).toContain('이대로 나누기')
})
it.each(['차단', '주의', '유지'])(
  '재시도 키를 유지하고 본인 결과만 보여 준다 (%s)',
  async (result) => {
    const keys: string[] = []
    const issue = { type: 'CARRIAGE_LIMITED', itemId: 1 }
    server.use(
      http.post(path, ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key')!)
        return keys.length === 1
          ? HttpResponse.error()
          : HttpResponse.json({ previewId: 'ok', appliedItemIds: [1, 2] })
      }),
      http.get('*/api/trips/:tripId/me/items', () =>
        HttpResponse.json({
          ...mockMyItems(),
          confirmedAt: result === '유지' ? '2026-12-23T00:00:00Z' : null,
          confirmBlockers: result === '차단' ? [{ ...issue, type: 'CARRIAGE_FORBIDDEN' }] : [],
          confirmWarnings: result === '주의' ? [issue] : [],
        }),
      ),
    )
    await open()
    await click('이대로 나누기')
    expect(keys).toHaveLength(1)
    await click('다시 적용')
    expect(keys[0]).toBeTruthy()
    expect(keys[1]).toBe(keys[0])
    expect(dialog()).toContain(
      result === '차단' ? '보관 위치 선택' : result === '주의' ? '주의 사항 확인' : '확정을 유지',
    )
  },
)
