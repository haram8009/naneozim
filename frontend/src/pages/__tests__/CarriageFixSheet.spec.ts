import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { setStepper, stepperValue } from '@/__tests__/stepper'
import { mockCarriagePreview, mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type Schemas = components['schemas']

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

/** 짐 추가(new)나 수정(201 보조배터리)을 열고 보낸 본문을 모은다. `total`은 이 짐을 뺀 내 보조배터리 수. */
async function open(page: 'new' | '201', total = page === 'new' ? 1 : 0) {
  const bodies: unknown[] = []
  const quantities: number[] = []
  const item = mockMyItems().items[5]!.item
  server.use(
    http.get('*/api/trips/:tripId/me/carriage-preview', ({ request }) => {
      const query = new URL(request.url).searchParams
      const quantity = Number(query.get('quantity'))
      quantities.push(quantity)
      return HttpResponse.json(mockCarriagePreview(query.get('name')!, total + quantity))
    }),
    http.post('*/api/trips/:tripId/items', async ({ request }) => {
      bodies.push(await request.json())
      return HttpResponse.json(item, { status: 201 })
    }),
    http.patch('*/api/trips/:tripId/items/:itemId', async ({ request }) => {
      bodies.push(await request.json())
      return HttpResponse.json(item)
    }),
  )
  const router = createAppRouter(createMemoryHistory())
  const w = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  wrapper = w
  await router.push(`/trips/tokyoTrip_42/my-items/${page}`)
  await flushPromises()
  const main = () => w.get('main')
  const label = (text: string) =>
    main()
      .findAll('label')
      .find((l) => l.text().replace(' (넣을 수 없음)', '') === text)!
  /** 폼을 채우고 그 수량의 판정이 올 때까지 기다린다. */
  async function fill(location: string | null, quantity = 1) {
    if (page === 'new') {
      await main()
        .get(`#${label('무엇을 챙기나요?').attributes('for')}`)
        .setValue('보조배터리')
      // 위험 품목이면 위치를 비우므로 그 뒤에 고른다(#803).
      await vi.waitFor(() => expect(w.text()).toContain('어디에 넣을지 골라 주세요'))
    }
    if (location) await label(location).get('input').setValue(true)
    if (quantity > 1) await setStepper(w, quantity)
    await vi.waitFor(() => expect(quantities[quantities.length - 1]).toBe(quantity))
    await flushPromises()
    await new Promise((resolve) => setTimeout(resolve, 30))
  }
  const press = async (text: string) => {
    await w
      .findAll('button')
      .find((b) => b.text() === text)!
      .trigger('click')
    await flushPromises()
  }
  return { w, router, bodies, fill, press, label, sheet: () => w.find('[role="dialog"]') }
}

describe('저장할 때 여는 반입 시트', () => {
  it('금지된 위치면 옮길 위치를 고르게 하고, 변경을 누르면 바꿔 저장한다', async () => {
    const { w, router, bodies, fill, press, sheet } = await open('new')
    await fill('위탁')
    await press('추가')
    expect(bodies).toEqual([])
    expect(sheet().text()).toContain('보조배터리는 위탁할 수 없어요')
    expect(w.get('main').attributes('inert')).toBeDefined()
    const radios = sheet().findAll<HTMLInputElement>('input')
    expect(radios.map((r) => [r.element.checked, r.element.disabled])).toEqual([
      [true, false],
      [false, true],
      [false, false],
    ])
    await radios[2]!.setValue(true)
    await press('몸에 지님으로 변경')
    expect(bodies).toEqual([expect.objectContaining({ location: 'ON_BODY' })])
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('my-items'))
  })

  it('나중에 수정은 그대로 저장한다', async () => {
    const { bodies, fill, press } = await open('new')
    await fill('위탁')
    await press('추가')
    await press('나중에 수정')
    expect(bodies).toEqual([expect.objectContaining({ location: 'CHECKED', quantity: 1 })])
  })

  it('시트를 닫으면 저장하지 않고 입력으로 돌아가 저장 버튼에 포커스를 둔다', async () => {
    const { w, bodies, fill, press, label, sheet } = await open('new')
    await fill('위탁')
    await press('추가')
    await sheet().trigger('keydown', { key: 'Escape' })
    await flushPromises()
    expect(sheet().exists()).toBe(false)
    expect(bodies).toEqual([])
    expect(label('위탁').get<HTMLInputElement>('input').element.checked).toBe(true)
    expect(w.get('main').attributes('inert')).toBeUndefined()
    expect(document.activeElement?.textContent?.trim()).toBe('추가')
  })

  it('기존 짐과 합쳐 한도를 넘으면 넣을 수 있는 수량으로 바꿔 저장한다', async () => {
    const { bodies, fill, press, sheet } = await open('new')
    await fill('기내', 2)
    await press('추가')
    expect(sheet().text()).toContain('수량을 1개 줄여 주세요')
    expect(sheet().text()).toContain('기존 1개와 합치면 3개로, 허용 수량은 2개예요.')
    await press('1개로 변경')
    expect(bodies).toEqual([expect.objectContaining({ location: 'CABIN', quantity: 1 })])
  })

  it('위치를 고르지 않아도 한도를 넘은 수량은 묻고, 위치는 미정으로 저장한다', async () => {
    const { bodies, fill, press, sheet } = await open('new')
    await fill(null, 2)
    await press('추가')
    expect(sheet().text()).toContain('수량을 1개 줄여 주세요')
    await press('1개로 변경')
    expect(bodies).toEqual([expect.objectContaining({ quantity: 1 })])
    expect(bodies[0]).not.toHaveProperty('location')
  })

  it('이미 한도가 찼으면 수량 변경 대신 돌아가기를 두고, 누르면 저장하지 않는다', async () => {
    const { w, bodies, fill, press, sheet } = await open('new', 2)
    await fill('기내')
    await press('추가')
    expect(sheet().text()).toContain('이미 2개를 챙겨서 더 넣을 수 없어요')
    expect(sheet().text()).not.toContain('변경')
    await press('돌아가기')
    expect(sheet().exists()).toBe(false)
    expect(bodies).toEqual([])
    expect(stepperValue(w)).toBe('1')
  })

  it('위치와 수량이 모두 걸리면 위치를 바꾼 뒤 수량을 이어서 묻는다', async () => {
    const { bodies, fill, press, sheet } = await open('new')
    await fill('위탁', 2)
    await press('추가')
    expect(sheet().text()).toContain('보조배터리는 위탁할 수 없어요')
    await press('기내로 변경')
    expect(bodies).toEqual([])
    expect(sheet().text()).toContain('수량을 1개 줄여 주세요')
    await press('1개로 변경')
    expect(bodies).toEqual([expect.objectContaining({ location: 'CABIN', quantity: 1 })])
  })

  it('짐 수정에서도 저장할 때 묻고, 원래 위치로 바꾸면 보낼 것이 없어 바로 돌아간다', async () => {
    const { router, bodies, fill, press, sheet } = await open('201')
    await fill('위탁')
    await press('저장')
    expect(sheet().text()).toContain('위탁할 수 없어요')
    await press('기내로 변경')
    expect(bodies).toEqual([])
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('my-items'))
  })

  it('바꾼 것이 없으면 판정이 금지여도 묻지 않고 돌아간다', async () => {
    const { router, bodies, press, sheet, fill } = await open('201', 2)
    await fill('기내')
    await press('저장')
    expect(sheet().exists()).toBe(false)
    expect(bodies).toEqual([])
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('my-items'))
  })

  it('저장이 실패하면 시트를 닫고 입력을 남긴다', async () => {
    const { w, fill, press, sheet } = await open('new')
    server.use(
      http.post('*/api/trips/:tripId/items', () =>
        HttpResponse.json(
          {
            code: 'INTERNAL_ERROR',
            message: '잠시 뒤 다시 해 주세요.',
          } satisfies Schemas['ErrorResponse'],
          { status: 500 },
        ),
      ),
    )
    await fill('위탁')
    await press('추가')
    await press('나중에 수정')
    expect(sheet().exists()).toBe(false)
    expect(w.text()).toContain('잠시 뒤 다시 해 주세요.')
    expect(w.get<HTMLInputElement>('main input').element.value).toBe('보조배터리')
  })
})
