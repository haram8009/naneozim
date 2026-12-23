import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { mockCarriagePreview, mockItemAnalysis, mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type Schemas = components['schemas']

let wrapper: VueWrapper | undefined
beforeEach(() =>
  server.use(
    http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
      const { rows } = (await request.json()) as Schemas['ItemAnalysesRequest']
      return HttpResponse.json({ rows: rows.map(({ name }) => mockItemAnalysis(name)) })
    }),
  ),
)
afterEach(() => wrapper?.unmount())

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, w: wrapper }
}
const NEW = '/trips/tokyoTrip_42/my-items/new'
const EDIT = '/trips/tokyoTrip_42/my-items/201'
const label = (w: VueWrapper, text: string) =>
  w.findAll('label').filter((l) => l.text().replace(' (넣을 수 없음)', '') === text)
const field = (w: VueWrapper, text: string) =>
  w.get<HTMLInputElement>(`[id="${label(w, text)[0]!.attributes('for')}"]`)
const radio = (w: VueWrapper, text: string) => label(w, text)[0]!.get('input')
const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)
async function press(w: VueWrapper, text: string) {
  await button(w, text)!.trigger('click')
  await flushPromises()
}
const sheet = (w: VueWrapper, text: string) =>
  w.findAll('[role="dialog"]').find((d) => d.text().includes(text))

const firework = mockCarriagePreview('폭죽').carriage!
const prohibited = () =>
  HttpResponse.json(
    {
      code: 'CARRIAGE_PROHIBITED',
      message: '비행기에 실을 수 없는 짐이에요.',
      latest: firework,
    } satisfies Schemas['CarriageProhibitedResponse'],
    { status: 409 },
  )

describe('반입 금지 (S25, #443)', () => {
  async function blocked() {
    server.use(http.post('*/api/trips/:tripId/items', prohibited))
    const opened = await open(NEW)
    const { w } = opened
    await field(w, '무엇을 챙기나요?').setValue('폭죽')
    await radio(w, '기내').setValue(true)
    await press(w, '추가')
    await vi.waitFor(() => expect(sheet(w, '등록할 수 없어요')).toBeDefined())
    return opened
  }

  it('EX-3-10 서버가 막으면 이유를 시트로 알리고 토스트는 띄우지 않는다', async () => {
    const { w } = await blocked()
    expect(sheet(w, '폭죽은 등록할 수 없어요')!.text()).toContain('폭발물이라 실을 수 없어요')
    expect(w.text()).not.toContain('비행기에 실을 수 없는 짐이에요.')
    expect(w.get('main').attributes('inert')).toBeDefined()
  })

  it('물품 수정은 입력을 남기고 이름 칸으로 돌아간다', async () => {
    const { w } = await blocked()
    await press(w, '물품 수정')
    expect(sheet(w, '등록할 수 없어요')).toBeUndefined()
    expect(document.activeElement).toBe(field(w, '무엇을 챙기나요?').element)
    expect(field(w, '무엇을 챙기나요?').element.value).toBe('폭죽')
  })

  it('목록으로는 저장하지 않고 내 짐으로 간다', async () => {
    const { router, w } = await blocked()
    await press(w, '목록으로')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('my-items'))
  })

  it('관련 규정 보기를 닫으면 시트로 돌아온다', async () => {
    const { w } = await blocked()
    await sheet(w, '등록할 수 없어요')!
      .findAll('button')
      .find((b) => b.text() === '관련 규정 보기')!
      .trigger('click')
    await flushPromises()
    const detail = w.get('[aria-label="반입 규정 상세"]')
    expect(detail.text()).toContain('비행기에 실을 수 없어요')
    await detail.get('button[aria-label="닫기"]').trigger('click')
    await flushPromises()
    expect(w.find('[aria-label="반입 규정 상세"]').exists()).toBe(false)
    expect(sheet(w, '등록할 수 없어요')).toBeDefined()
    expect(document.activeElement?.textContent?.trim()).toBe('관련 규정 보기')
  })

  it('짐 수정에서 막히면 저장할 수 없다고 알리고 폼을 덮지 않는다', async () => {
    server.use(http.patch('*/api/trips/:tripId/items/:itemId', prohibited))
    const { w } = await open(EDIT)
    await field(w, '무엇을 챙기나요?').setValue('폭죽')
    await press(w, '저장')
    await vi.waitFor(() => expect(sheet(w, '폭죽은 저장할 수 없어요')).toBeDefined())
    await press(w, '물품 수정')
    expect(field(w, '무엇을 챙기나요?').element.value).toBe('폭죽')
  })

  it('공용 짐 추가와 수정도 같은 시트로 알린다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/items', prohibited),
      http.patch('*/api/trips/:tripId/items/:itemId', prohibited),
    )
    const added = await open('/trips/tokyoTrip_42/shared-items/new')
    await field(added.w, '무엇을 가져가나요?').setValue('폭죽')
    await press(added.w, '공용 짐 추가')
    await vi.waitFor(() => expect(sheet(added.w, '폭죽은 등록할 수 없어요')).toBeDefined())
    await press(added.w, '목록으로')
    await vi.waitFor(() => expect(added.router.currentRoute.value.name).toBe('trip-home'))
    added.w.unmount()
    const id = mockTripHome('tokyoTrip_42').sharedItems[0]!.id
    const { w } = await open(`/trips/tokyoTrip_42/shared-items/${id}`)
    await field(w, '무엇을 가져가나요?').setValue('폭죽')
    await press(w, '저장하기')
    await vi.waitFor(() => expect(sheet(w, '폭죽은 저장할 수 없어요')).toBeDefined())
  })
})

describe('짐 추가의 재전송 보호 (EX-3-13 · EX-3-14, #443)', () => {
  function capture(respond: () => Response) {
    const keys: (string | null)[] = []
    server.use(
      http.post('*/api/trips/:tripId/items', ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key'))
        return respond()
      }),
    )
    return keys
  }

  it.each([
    [NEW, '무엇을 챙기나요?', '추가'],
    ['/trips/tokyoTrip_42/shared-items/new', '무엇을 가져가나요?', '공용 짐 추가'],
  ])(
    '%s 답을 받지 못해 다시 누르면 같은 키를, 내용을 바꾸면 새 키를 쓴다',
    async (path, name, add) => {
      const keys = capture(() => HttpResponse.error())
      const { w } = await open(path)
      await field(w, name).setValue('운동화')
      await press(w, add)
      await vi.waitFor(() => expect(keys).toHaveLength(1))
      await flushPromises()
      await press(w, add)
      await vi.waitFor(() => expect(keys).toHaveLength(2))
      await field(w, name).setValue('카메라')
      await flushPromises()
      await press(w, add)
      await vi.waitFor(() => expect(keys).toHaveLength(3))
      expect(keys[0]).toMatch(/^[0-9a-f-]{36}$/)
      expect(keys[1]).toBe(keys[0])
      expect(keys[2]).not.toBe(keys[0])
    },
  )

  it('이미 만들었다가 지운 짐이면 다음에는 새 키로 보낸다', async () => {
    const keys = capture(() =>
      HttpResponse.json(
        {
          code: 'ITEM_NOT_FOUND',
          message: '짐을 찾을 수 없어요.',
        } satisfies Schemas['ErrorResponse'],
        { status: 404 },
      ),
    )
    const { w } = await open(NEW)
    await field(w, '무엇을 챙기나요?').setValue('운동화')
    await press(w, '추가')
    await vi.waitFor(() => expect(keys).toHaveLength(1))
    await flushPromises()
    await press(w, '추가')
    await vi.waitFor(() => expect(keys).toHaveLength(2))
    expect(keys[1]).not.toBe(keys[0])
  })
})

describe('합산 수량과 저장 뒤 사유 (#443)', () => {
  it('EX-3-08 한도를 넘으면 수량 칸 아래에 합계와 허용 수량을 보인다', async () => {
    const { w } = await open(NEW)
    await field(w, '무엇을 챙기나요?').setValue('보조배터리')
    await radio(w, '기내').setValue(true)
    await w.get('button[aria-label="하나 늘리기"]').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('기존 1개 포함 총 3개 · 허용 2개'))
    expect(w.text()).toContain('수량을 1개 줄여 주세요')
  })

  it.each([
    [['QUANTITY_EXCEEDED'], true],
    [[], false],
  ] as const)('EX-3-12 저장 뒤 사유가 %j이면 새로 생긴 것만 알린다', async (findings, told) => {
    server.use(
      http.post('*/api/trips/:tripId/items', () =>
        HttpResponse.json(
          {
            ...mockMyItems().items[5]!.item,
            findings: [...findings],
          } satisfies Schemas['SavedItemResponse'],
          { status: 201 },
        ),
      ),
    )
    const { router, w } = await open(NEW)
    await field(w, '무엇을 챙기나요?').setValue('운동화')
    await radio(w, '기내').setValue(true)
    await new Promise((resolve) => setTimeout(resolve, 400))
    await flushPromises()
    await press(w, '추가')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('my-items'))
    const text = '저장하는 동안 반입 조건이 바뀌었어요. 내 짐에서 확인해 주세요.'
    if (told) expect(w.text()).toContain(text)
    else expect(w.text()).not.toContain(text)
  })
})
