import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { mockCatalogSuggestion } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type Preferences = components['schemas']['AiPreferencesResponse']
type UpdateRequest = components['schemas']['UpdateAiPreferencesRequest']

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

/** 저장된 선택을 정하고, 보낸 선택과 찾은 이름을 모아 돌려준다. */
function serve(textEnabled: boolean | null, ai = { on: true }) {
  const choices: UpdateRequest[] = []
  const names: string[] = []
  const saved = (): Preferences => ({
    textEnabled,
    photoAcknowledged: null,
    noticeVersion: { text: 4, photo: 1 },
    available: { text: ai.on, photo: false },
  })
  server.use(
    http.get('*/api/me/ai-preferences', () => HttpResponse.json(saved())),
    http.patch('*/api/me/ai-preferences', async ({ request }) => {
      const body = (await request.json()) as UpdateRequest
      choices.push(body)
      textEnabled = body.enabled
      return HttpResponse.json(saved())
    }),
    http.post('*/api/trips/:tripId/catalog-suggestions', async ({ request }) => {
      const { name } = (await request.json()) as components['schemas']['CatalogSuggestionRequest']
      names.push(name)
      return HttpResponse.json(mockCatalogSuggestion(name))
    }),
  )
  return { choices, names }
}

/** 짐 추가에 사전에 없는 이름을 적고 [비슷한 품목 찾기]를 누른다. */
async function search() {
  const router = createAppRouter(createMemoryHistory())
  const w = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  wrapper = w
  await router.push('/trips/tokyoTrip_42/my-items/new')
  await router.isReady()
  await flushPromises()
  await nameField(w).setValue('배터리')
  await vi.waitFor(() => expect(button(w, FIND)).toBeDefined())
  await button(w, FIND)!.trigger('click')
  return w
}

const FIND = '비슷한 품목 찾기'
const NOTICE = '짐 이름을 AI에 보낼까요?'
const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)
const nameField = (w: VueWrapper) =>
  w.get<HTMLInputElement>(
    `#${w
      .findAll('label')
      .find((l) => l.text() === '무엇을 챙기나요?')!
      .attributes('for')}`,
  )
const title = (w: VueWrapper) => w.find('[role="dialog"] h2')
const noticeShown = (w: VueWrapper) => vi.waitFor(() => expect(title(w).text()).toBe(NOTICE))

describe('짐 이름 전송 안내', () => {
  it('고르지 않았으면 이름을 보내기 전에 안내하고 뒤 화면을 막는다', async () => {
    const { choices, names } = serve(null)
    const w = await search()
    await noticeShown(w)
    expect(w.get('main').attributes('inert')).toBeDefined()
    const sent = w.findAll('[role="dialog"] dl > div').map((row) => row.text())
    expect(sent).toEqual(['보내는 정보입력한 물품명', '받는 곳OpenAI'])
    expect(names).toEqual([])
    expect(choices).toEqual([])
  })

  it('[허용하기]를 누르면 허용을 저장하고 바로 후보를 보인다', async () => {
    const { choices, names } = serve(null)
    const w = await search()
    await noticeShown(w)
    await button(w, '허용하기')!.trigger('click')
    await vi.waitFor(() => expect(title(w).text()).toBe('어떤 배터리인가요?'))
    expect(choices).toEqual([{ channel: 'TEXT', enabled: true, noticeVersion: 4 }])
    expect(names).toEqual(['배터리'])
  })

  it('[허용 안 함]를 누르면 거절을 저장하고 이름을 보내지 않는다. 그대로 저장할 수 있다', async () => {
    const { choices, names } = serve(null)
    const w = await search()
    await noticeShown(w)
    await button(w, '허용 안 함')!.trigger('click')
    await vi.waitFor(() => expect(title(w).exists()).toBe(false))
    expect(choices).toEqual([{ channel: 'TEXT', enabled: false, noticeVersion: 4 }])
    expect(names).toEqual([])
    expect(w.get('main').attributes('inert')).toBeUndefined()
    expect(document.activeElement?.textContent?.trim()).toBe(FIND)
    expect(button(w, '추가')!.attributes('disabled')).toBeUndefined()
  })

  it('고르지 않고 닫으면 아무것도 저장하지 않는다', async () => {
    const { choices, names } = serve(null)
    const w = await search()
    await noticeShown(w)
    await w.get('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    await vi.waitFor(() => expect(title(w).exists()).toBe(false))
    expect(choices).toEqual([])
    expect(names).toEqual([])
  })

  it('이미 허용했으면 안내 없이 찾는다', async () => {
    const { choices, names } = serve(true)
    const w = await search()
    await vi.waitFor(() => expect(title(w).text()).toBe('어떤 배터리인가요?'))
    expect(choices).toEqual([])
    expect(names).toEqual(['배터리'])
  })

  it('거절한 사람이 찾기를 누르면 다시 안내하고, 또 거절하면 다시 저장하지 않는다', async () => {
    const { choices, names } = serve(false)
    const w = await search()
    await noticeShown(w)
    await button(w, '허용 안 함')!.trigger('click')
    await vi.waitFor(() => expect(title(w).exists()).toBe(false))
    expect(choices).toEqual([])
    expect(names).toEqual([])
  })

  it('허용을 저장하지 못하면 이름을 보내지 않고 안내를 남긴다', async () => {
    const { names } = serve(null)
    server.use(http.patch('*/api/me/ai-preferences', () => HttpResponse.error()))
    const w = await search()
    await noticeShown(w)
    await button(w, '허용하기')!.trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('잠시 후 다시 시도해 주세요.'))
    expect(title(w).text()).toBe(NOTICE)
    expect(names).toEqual([])
  })

  it.each([null, true])(
    'AI가 꺼져 있으면(선택 %s) 안내도 요청도 하지 않고 찾기를 숨긴다',
    async (textEnabled) => {
      const { choices, names } = serve(textEnabled, { on: false })
      const w = await search()
      await vi.waitFor(() => expect(w.text()).not.toContain('찾는 중이에요'))
      expect(button(w, FIND)).toBeUndefined()
      expect(title(w).exists()).toBe(false)
      expect(w.text()).toContain('확인 필요')
      expect(document.activeElement?.textContent).toContain('확인 필요')
      expect(choices).toEqual([])
      expect(names).toEqual([])
    },
  )

  it('설정을 불러오지 못한 뒤 다시 눌러 꺼진 것을 알면 찾지 못했다는 말을 지운다', async () => {
    serve(null, { on: false })
    server.use(http.get('*/api/me/ai-preferences', () => HttpResponse.error(), { once: true }))
    const w = await search()
    await vi.waitFor(() => expect(w.text()).toContain('비슷한 품목을 찾지 못했어요.'))
    await button(w, FIND)!.trigger('click')
    await vi.waitFor(() => expect(w.text()).not.toContain('비슷한 품목을 찾지 못했어요.'))
    expect(w.text()).toContain('이름만으로는 반입 규칙을 확인할 수 없어요.')
    expect(button(w, FIND)).toBeUndefined()
  })

  it('안내를 보는 사이 AI가 꺼져 허용이 거절되면 안내를 닫고 찾기를 숨긴다', async () => {
    const ai = { on: true }
    const { names } = serve(null, ai)
    const w = await search()
    await noticeShown(w)
    ai.on = false
    server.use(
      http.patch('*/api/me/ai-preferences', () =>
        HttpResponse.json(
          { code: 'INVALID_INPUT', message: '입력을 확인해 주세요.' },
          { status: 400 },
        ),
      ),
    )
    await button(w, '허용하기')!.trigger('click')
    await vi.waitFor(() => expect(title(w).exists()).toBe(false))
    expect(button(w, FIND)).toBeUndefined()
    expect(names).toEqual([])
  })

  it('선택을 불러오지 못하면 이름을 보내지 않고 후보 없음으로 둔다', async () => {
    const { names } = serve(true)
    server.use(http.get('*/api/me/ai-preferences', () => HttpResponse.error()))
    const w = await search()
    await vi.waitFor(() => expect(w.text()).toContain('비슷한 품목을 찾지 못했어요.'))
    expect(names).toEqual([])
  })

  it('선택을 불러오는 사이 이름을 고치면 안내도 요청도 하지 않는다', async () => {
    const { names } = serve(true)
    server.use(
      http.get('*/api/me/ai-preferences', async () => {
        await delay(30)
        return HttpResponse.json({
          textEnabled: true,
          photoAcknowledged: null,
          noticeVersion: { text: 4, photo: 1 },
          available: { text: true, photo: true },
        } satisfies Preferences)
      }),
    )
    const w = await search()
    await nameField(w).setValue('배터리팩')
    await delay(80)
    await flushPromises()
    expect(names).toEqual([])
    expect(title(w).exists()).toBe(false)
  })
})
