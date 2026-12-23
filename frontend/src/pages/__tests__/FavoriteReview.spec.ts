import { afterEach, expect, it, vi } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<typeof goToLogin>() }))

const get = '*/api/trips/:tripId/me/favorite-candidates'
const post = '*/api/trips/:tripId/me/favorite-review'
const item = {
  itemId: 1,
  version: 4,
  name: '목베개',
  quantity: 1,
  weightG: null,
  location: null,
  tripCount: 3,
  checked: false,
}
const items = [item, { ...item, itemId: 2, name: '손수건', tripCount: 2, checked: true }]
let w: VueWrapper
afterEach(() => w?.unmount())
async function open(pending = true, rows = items, manualAvailable = true) {
  const loaded = vi.fn<() => void>()
  server.use(
    http.get(get, ({ request }) => {
      loaded()
      return HttpResponse.json({
        pending,
        manualAvailable,
        items: pending || new URL(request.url).searchParams.get('manual') === 'true' ? rows : [],
      } satisfies components['schemas']['FavoriteCandidatesResponse'])
    }),
  )
  const router = createAppRouter(createMemoryHistory())
  await router.push('/trips/tokyoTrip_42')
  w = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await vi.waitFor(() => expect(w.text()).toContain('여행방 홈'))
  await vi.waitFor(() => expect(loaded).toHaveBeenCalled())
}
const button = (name: string) => w.findAll('button').find((b) => b.text() === name)!
const dialog = () => w.find('[role="dialog"]')
const shown = () => vi.waitFor(() => expect(dialog().text()).toContain('목베개'))
it('3회 이상만 선택하고 저장 실패 후에도 변경한 선택을 유지해 재시도한다', async () => {
  const calls: unknown[] = []
  server.use(
    http.post(post, async ({ request }) => {
      calls.push(await request.json())
      return calls.length === 1 ? HttpResponse.error() : new HttpResponse(null, { status: 204 })
    }),
  )
  await open()
  await shown()
  const checks = dialog().findAll<HTMLInputElement>('input[type="checkbox"]')
  expect(checks.map((c) => c.element.checked)).toEqual([true, false])
  await checks[0]!.trigger('click')
  await checks[1]!.trigger('click')
  await button('선택한 짐 저장').trigger('click')
  await vi.waitFor(() => expect(dialog().text()).toContain('다시 시도'))
  await button('다시 시도').trigger('click')
  await vi.waitFor(() => expect(dialog().exists()).toBe(false))
  const body = { action: 'SAVE', rows: [{ itemId: 2, version: 4 }] }
  expect(calls).toEqual([body, body])
})
it.each(['닫기', '건너뛰기', '후보 없음'])('%s 상황에서 SKIP 한 번으로 완료한다', async (how) => {
  const calls: unknown[] = []
  server.use(
    http.post(post, async ({ request }) => {
      calls.push(await request.json())
      return new HttpResponse(null, { status: 204 })
    }),
  )
  await open(true, how === '후보 없음' ? [] : items)
  if (how !== '후보 없음') {
    await shown()
    if (how === '닫기') await dialog().trigger('keydown', { key: 'Escape' })
    else await button(how).trigger('click')
  }
  await vi.waitFor(() => expect(calls).toEqual([{ action: 'SKIP', rows: [] }]))
  await vi.waitFor(() => expect(dialog().exists()).toBe(false))
})
it('추천이 끝난 방은 직접 저장으로만 다시 연다', async () => {
  const calls: unknown[] = []
  server.use(
    http.post(post, async ({ request }) => {
      calls.push(await request.json())
      return new HttpResponse(null, { status: 204 })
    }),
  )
  await open(false)
  await vi.waitFor(() => expect(button('지난 여행에서 직접 저장')).toBeDefined())
  expect(dialog().exists()).toBe(false)
  await button('지난 여행에서 직접 저장').trigger('click')
  await shown()
  await button('닫기').trigger('click')
  expect(calls).toEqual([])
  await button('지난 여행에서 직접 저장').trigger('click')
  await shown()
  await button('선택한 짐 저장').trigger('click')
  await vi.waitFor(() =>
    expect(calls).toEqual([{ action: 'MANUAL', rows: [{ itemId: 1, version: 4 }] }]),
  )
})

it('건너뛰기 실패 후 저장과 구분해서 다시 건너뛴다', async () => {
  const calls: unknown[] = []
  server.use(
    http.post(post, async ({ request }) => {
      calls.push(await request.json())
      return calls.length === 1 ? HttpResponse.error() : new HttpResponse(null, { status: 204 })
    }),
  )
  await open()
  await shown()
  await button('건너뛰기').trigger('click')
  await vi.waitFor(() => expect(button('다시 건너뛰기')).toBeDefined())
  await button('다시 건너뛰기').trigger('click')
  await vi.waitFor(() => expect(dialog().exists()).toBe(false))
  expect(calls).toEqual(Array(2).fill({ action: 'SKIP', rows: [] }))
})
it('방에서 나갔거나 방이 닫혔으면 추천을 닫고 내 여행으로 이동한다', async () => {
  server.use(
    http.post(post, () =>
      HttpResponse.json(
        { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' },
        { status: 404 },
      ),
    ),
  )
  await open()
  await shown()
  await button('선택한 짐 저장').trigger('click')
  await vi.waitFor(() => expect(w.get('h1').text()).toBe('내 여행'))
})

it('변경된 짐을 다시 조회해 후보가 사라져도 서버 안내를 남긴다', async () => {
  const rows = [item]
  const message = '다른 기기에서 짐을 변경했어요.'
  await open(true, rows)
  await shown()
  rows.pop()
  server.use(
    http.post(post, () => HttpResponse.json({ code: 'INVALID_INPUT', message }, { status: 400 }), {
      once: true,
    }),
  )
  await button('선택한 짐 저장').trigger('click')
  await vi.waitFor(() => expect(dialog().exists()).toBe(false))
  expect(w.text()).toContain(message)
})

it('저장 후보가 변경되면 선택을 유지하고 최신 버전으로 다시 저장한다', async () => {
  const rows = items.map((row) => ({ ...row }))
  const calls: unknown[] = []
  server.use(
    http.post(post, async ({ request }) => {
      calls.push(await request.json())
      if (calls.length === 1) {
        rows[1]!.version = 5
        rows[1]!.name = '면 손수건'
        return HttpResponse.json(
          { code: 'INVALID_INPUT', message: '짐이 변경됐어요.' },
          { status: 400 },
        )
      }
      return new HttpResponse(null, { status: 204 })
    }),
  )
  await open(true, rows)
  await shown()
  const checks = () => dialog().findAll<HTMLInputElement>('input[type="checkbox"]')
  await checks()[0]!.trigger('click')
  await checks()[1]!.trigger('click')
  await button('선택한 짐 저장').trigger('click')
  await vi.waitFor(() => expect(dialog().text()).toContain('면 손수건'))
  expect(dialog().text()).toContain('짐이 변경됐어요.')
  expect(checks().map((c) => c.element.checked)).toEqual([false, true])
  await button('다시 시도').trigger('click')
  await vi.waitFor(() => expect(dialog().exists()).toBe(false))
  expect(calls).toEqual(
    [4, 5].map((version) => ({ action: 'SAVE', rows: [{ itemId: 2, version }] })),
  )
})

it('저장 중 로그인이 풀리면 여행방 주소를 들고 로그인으로 보낸다', async () => {
  server.use(
    http.post(post, () =>
      HttpResponse.json(
        { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' },
        { status: 401 },
      ),
    ),
  )
  await open()
  await shown()
  await button('선택한 짐 저장').trigger('click')
  await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42'))
})

it('모의 방이나 종료 전 여행은 추천과 직접 저장을 숨기고 완료 요청을 보내지 않는다', async () => {
  const submitted = vi.fn<() => void>()
  server.use(
    http.post(post, () => {
      submitted()
      return new HttpResponse(null, { status: 204 })
    }),
  )
  await open(false, [], false)
  expect(dialog().exists()).toBe(false)
  expect(button('지난 여행에서 직접 저장')).toBeUndefined()
  expect(submitted).not.toHaveBeenCalled()
})
