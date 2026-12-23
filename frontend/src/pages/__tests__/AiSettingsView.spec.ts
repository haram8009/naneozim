import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type Preferences = components['schemas']['AiPreferencesResponse']
type UpdateRequest = components['schemas']['UpdateAiPreferencesRequest']
type ErrorResponse = components['schemas']['ErrorResponse']

const PATH = '/trips/tokyoTrip_42/menu/account/ai'
let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>
afterEach(() => wrapper?.unmount())

async function open(path = PATH) {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

const preferences = (
  textEnabled: boolean | null,
  photoAcknowledged: boolean | null,
  text = 1,
  available = { text: true, photo: true },
): Preferences => ({
  textEnabled,
  photoAcknowledged,
  noticeVersion: { text, photo: 3 },
  available,
})

const failure = (status: number, code: ErrorResponse['code'], message: string) => () =>
  HttpResponse.json({ code, message } satisfies ErrorResponse, { status })

/** GET은 `saved`를, PATCH는 바꾼 항목만 고친 값을 준다. 받은 본문을 모아 돌려준다. */
function serve(saved: Preferences) {
  const bodies: UpdateRequest[] = []
  server.use(
    http.get('*/api/me/ai-preferences', () => HttpResponse.json(saved)),
    http.patch('*/api/me/ai-preferences', async ({ request }) => {
      const body = (await request.json()) as UpdateRequest
      bodies.push(body)
      await delay(10)
      if (body.channel === 'TEXT') saved = { ...saved, textEnabled: body.enabled }
      else saved = { ...saved, photoAcknowledged: body.enabled }
      return HttpResponse.json(saved)
    }),
  )
  return bodies
}

const switches = (w: VueWrapper) => w.findAll('[role="switch"]')
const ready = (w: VueWrapper) => vi.waitFor(() => expect(switches(w)).toHaveLength(2))
const states = (w: VueWrapper) => switches(w).map((s) => s.attributes('aria-checked'))

describe('AI 전송 설정', () => {
  it.each([
    [PATH, 'my-account'],
    ['/account/ai', 'account'],
  ])('%s의 닫기는 연 내 계정으로 간다', async (path, name) => {
    const w = await open(path)
    expect(w.get('h1').text()).toBe('AI 전송 설정')
    await w.get('[aria-label="닫기"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe(name))
  })

  it('고르지 않은 항목은 꺼진 모습에 아직 선택하지 않았다고 알린다', async () => {
    serve(preferences(null, null))
    const w = await open()
    await ready(w)
    expect(states(w)).toEqual(['false', 'false'])
    for (const row of switches(w)) expect(row.text()).toContain('아직 선택하지 않았어요.')
  })

  it('항목 이름과 하루 이용 한도를 보인다', async () => {
    serve(preferences(true, true))
    const w = await open()
    await ready(w)
    const names = switches(w).map((s) => w.get(`#${s.attributes('aria-labelledby')}`).text())
    expect(names).toEqual(['물품명 자동 분석', '사진으로 짐 확인'])
    const limits = w.findAll('main dl > div').map((row) => row.text())
    expect(limits).toEqual(['물품명 분석30회', '사진 확인10회'])
    expect(w.text()).toContain('한국 시간 자정에 초기화돼요.')
  })

  it('서버에서 꺼 둔 항목은 보이지 않는다', async () => {
    serve(preferences(null, null, 1, { text: true, photo: false }))
    const w = await open()
    await vi.waitFor(() => expect(switches(w)).toHaveLength(1))
    expect(switches(w)[0]!.text()).toContain('물품명 자동 분석')
    expect(w.findAll('main dl > div').map((row) => row.text())).toEqual(['물품명 분석30회'])
    expect(w.get('main').text()).not.toContain('사진')
  })

  it('둘 다 꺼 두었으면 스위치 대신 보내지 않는다고 알린다', async () => {
    serve(preferences(true, null, 1, { text: false, photo: false }))
    const w = await open()
    await vi.waitFor(() =>
      expect(w.get('main').text()).toContain('지금은 짐 이름과 사진을 AI로 보내지 않아요.'),
    )
    expect(switches(w)).toHaveLength(0)
    expect(w.text()).not.toContain('하루 이용 한도')
  })

  it('화면을 연 뒤 서버에서 꺼 허용이 거절되면 그 스위치를 숨긴다', async () => {
    serve(preferences(null, null))
    const w = await open()
    await ready(w)
    server.use(
      http.get('*/api/me/ai-preferences', () =>
        HttpResponse.json(preferences(null, null, 1, { text: false, photo: true })),
      ),
      http.patch(
        '*/api/me/ai-preferences',
        failure(400, 'INVALID_INPUT', '입력한 내용을 다시 확인해 주세요.'),
      ),
    )
    await switches(w)[0]!.trigger('click')
    await vi.waitFor(() => expect(switches(w)).toHaveLength(1))
    expect(switches(w)[0]!.text()).toContain('사진으로 짐 확인')
  })

  it('거절한 항목과 허용한 항목을 따로 보인다', async () => {
    serve(preferences(false, true))
    const w = await open()
    await ready(w)
    expect(states(w)).toEqual(['false', 'true'])
    expect(w.text()).not.toContain('아직 선택하지 않았어요.')
    expect(switches(w)[1]!.text()).toContain('매번 다시 확인')
  })

  it.each([
    [0, { channel: 'TEXT', enabled: true, noticeVersion: 2 }, ['true', 'false']],
    [1, { channel: 'PHOTO', enabled: true, noticeVersion: 3 }, ['false', 'true']],
  ] as const)('%i번째 줄을 켜면 그 항목만 안내 버전과 보낸다', async (index, body, after) => {
    const bodies = serve(preferences(null, null, 2))
    const w = await open()
    await ready(w)
    await switches(w)[index]!.trigger('click')
    await vi.waitFor(() => expect(states(w)).toEqual(after))
    expect(bodies).toEqual([body])
  })

  it('켜 둔 항목을 끄면 거절을 보낸다', async () => {
    const bodies = serve(preferences(true, true))
    const w = await open()
    await ready(w)
    await switches(w)[0]!.trigger('click')
    await vi.waitFor(() => expect(states(w)).toEqual(['false', 'true']))
    expect(bodies).toEqual([{ channel: 'TEXT', enabled: false, noticeVersion: 1 }])
  })

  it('저장하는 동안 두 줄을 잠그고 한 번만 보낸다', async () => {
    const bodies = serve(preferences(null, null))
    const w = await open()
    await ready(w)
    await switches(w)[0]!.trigger('click')
    expect(switches(w).map((s) => s.attributes('aria-disabled'))).toEqual(['true', 'true'])
    await switches(w)[0]!.trigger('click')
    await switches(w)[1]!.trigger('click')
    await vi.waitFor(() => expect(states(w)).toEqual(['true', 'false']))
    expect(switches(w)[0]!.attributes('aria-disabled')).toBe('false')
    expect(bodies).toHaveLength(1)
  })

  it('저장하지 못하면 앞 선택을 그대로 두고 알린다', async () => {
    serve(preferences(true, null))
    server.use(http.patch('*/api/me/ai-preferences', () => HttpResponse.error()))
    const w = await open()
    await ready(w)
    await switches(w)[0]!.trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('잠시 후 다시 시도해 주세요.'))
    expect(states(w)).toEqual(['true', 'false'])
  })

  it('그사이 안내가 바뀌었으면(400) 새 안내 버전을 다시 불러온다', async () => {
    serve(preferences(null, null))
    const w = await open()
    await ready(w)
    const bodies = serve(preferences(null, true, 2))
    server.use(
      http.patch(
        '*/api/me/ai-preferences',
        failure(400, 'INVALID_INPUT', '입력한 내용을 확인해 주세요.'),
        { once: true },
      ),
    )
    await switches(w)[0]!.trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('입력한 내용을 확인해 주세요.'))
    await vi.waitFor(() => expect(states(w)).toEqual(['false', 'true']))
    await switches(w)[0]!.trigger('click')
    await vi.waitFor(() => expect(states(w)).toEqual(['true', 'true']))
    expect(bodies).toEqual([{ channel: 'TEXT', enabled: true, noticeVersion: 2 }])
  })

  it('불러오지 못하면 다시 불러올 수 있다', async () => {
    server.use(http.get('*/api/me/ai-preferences', () => HttpResponse.error()))
    const w = await open()
    await vi.waitFor(() => expect(w.text()).toContain('설정을 불러오지 못했어요.'))
    expect(switches(w)).toHaveLength(0)
    serve(preferences(true, null))
    await w
      .findAll('button')
      .find((b) => b.text() === '다시 불러오기')!
      .trigger('click')
    await ready(w)
    expect(states(w)).toEqual(['true', 'false'])
  })

  it('화면을 떠난 뒤 온 실패는 알리지 않는다', async () => {
    serve(preferences(null, null))
    const w = await open()
    await ready(w)
    server.use(
      http.patch('*/api/me/ai-preferences', async () => {
        await delay(20)
        return HttpResponse.error()
      }),
    )
    await switches(w)[0]!.trigger('click')
    await router.push('/trips/tokyoTrip_42/menu/account')
    await delay(50)
    await flushPromises()
    expect(w.text()).not.toContain('잠시 후 다시 시도해 주세요.')
  })
})
