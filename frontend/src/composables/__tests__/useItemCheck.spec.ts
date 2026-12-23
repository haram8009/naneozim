import { afterEach, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { collectEvents } from '@/__tests__/collectEvents'
import App from '@/App.vue'
import { mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { configureBeta, setBetaConsent } from '@/utils/betaEvents'

type S = components['schemas']
const ROOM = '/trips/tokyoTrip_42'

let wrapper: VueWrapper | undefined
afterEach(() => {
  setBetaConsent(false)
  configureBeta('')
  wrapper?.unmount()
})

/** 체크를 기억하는 서버. 미정인 공용 짐을 체크하면 나(1)를 담당자로 정한다. fail을 켜면 체크 요청이 실패한다. */
function rememberChecks(name: string) {
  const state = { checked: false, fail: false, requests: [] as boolean[] }
  const mine = mockMyItems()
  const home = mockTripHome('tokyoTrip_42')
  const targets = [...mine.items.map(({ item }) => item), ...home.sharedItems].filter(
    (item) => item.name === name,
  )
  const apply = () => targets.forEach((item) => (item.checked = state.checked))
  apply()
  server.use(
    http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(mine)),
    http.get('*/api/trips/:tripId', () => HttpResponse.json(home)),
    http.post('*/api/trips/:tripId/items/:itemId/check', async ({ request }) => {
      const { checked } = (await request.json()) as S['CheckItemRequest']
      state.requests.push(checked)
      if (state.fail)
        return HttpResponse.json(
          { code: 'INTERNAL_ERROR', message: '실패' } satisfies S['ErrorResponse'],
          { status: 500 },
        )
      state.checked = checked
      apply()
      if (checked)
        targets
          .filter((item) => item.category === 'SHARED')
          .forEach((item) => (item.assigneeMemberId ??= 1))
      return HttpResponse.json(targets[0]!)
    }),
  )
  return state
}

it.each([
  ['내 짐의 개인 짐', ROOM + '/my-items', '보조배터리 10000mAh'],
  ['내 짐의 공용 짐', ROOM + '/my-items', '110V 어댑터'],
  ['여행방 홈의 공용 짐', ROOM, '110V 어댑터'],
])('%s은 체크할 때만 이용 분석에 세고 해제와 실패는 세지 않는다', async (_, path, name) => {
  const state = rememberChecks(name)
  const events = collectEvents()
  const router = createAppRouter(createMemoryHistory())
  const w = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  wrapper = w
  await router.push(path)
  await router.isReady()

  const box = () => w.find<HTMLInputElement>(`input[type="checkbox"][aria-label="${name}"]`)
  /** 상자를 눌러 저장·재조회까지 끝낸 뒤, 지금까지 센 체크 수를 본다. */
  async function press(checked: boolean, counted: number) {
    await vi.waitFor(async () => {
      // 홈은 챙긴 짐을 접어 둔다.
      const folded = w.findAll('button[aria-expanded="false"]')
      const packed = folded.find((b) => b.text().startsWith('챙긴 짐'))
      if (!box().exists()) await packed?.trigger('click')
      expect(box().element.checked).toBe(!checked)
    })
    const sent = state.requests.length
    await box().setValue(checked)
    await vi.waitFor(() => expect(state.requests).toHaveLength(sent + 1))
    expect(state.requests[sent]).toBe(checked)
    // 늦게 나가는 이벤트도 잡는다.
    await new Promise((resolve) => setTimeout(resolve, 50))
    await flushPromises()
    expect(events).toEqual(Array(counted).fill('item_checked'))
  }

  state.fail = true
  await press(true, 0)
  state.fail = false
  await press(true, 1)
  await press(false, 1)
  await press(true, 2)
})

it('담당자 없는 공용 짐을 체크해 내가 담당자가 되어도 체크만 세고 직접 맡기로 세지 않는다', async () => {
  const state = rememberChecks('멀티탭')
  const events = collectEvents()
  const router = createAppRouter(createMemoryHistory())
  const w = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  wrapper = w
  await router.push(ROOM)
  await router.isReady()
  await vi.waitFor(() =>
    expect(w.find('[aria-label^="멀티탭 가져갈 사람 정하기"]').exists()).toBe(true),
  )

  await w.get('input[type="checkbox"][aria-label="멀티탭"]').setValue(true)
  await vi.waitFor(() => expect(events).toContain('item_checked'))
  // 다시 불러온 홈까지 반영하고, 늦게 나가는 이벤트도 잡는다.
  await new Promise((resolve) => setTimeout(resolve, 50))
  await flushPromises()
  await w.get('button[aria-expanded="false"]').trigger('click')
  expect(w.find('[aria-label="멀티탭 가져갈 사람 바꾸기, 지금 나"]').exists()).toBe(true)
  expect(state.requests).toEqual([true])
  expect(events).toEqual(['item_checked'])
})
