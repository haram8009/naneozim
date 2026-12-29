import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { mockCarriagePreview, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type Schemas = components['schemas']

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

const none = { note: null, sourceUrl: null, effectiveDate: null }
function reason(
  code: Schemas['CarriageReasonCode'],
  rest: Partial<Schemas['CarriageReason']> = {},
) {
  return { code, ...none, totalQuantity: null, maxQuantity: null, ...rest }
}

/** 위탁 판정만 바꾼 미리보기 */
function checkedIs(verdict: Partial<Schemas['CarriageVerdict']>) {
  const preview: Schemas['CarriagePreviewResponse'] = mockCarriagePreview('보조배터리')
  preview.carriage!.CHECKED = { result: 'FORBIDDEN', ...none, reasons: [], ...verdict }
  server.use(http.get('*/api/trips/:tripId/me/carriage-preview', () => HttpResponse.json(preview)))
}

async function open() {
  const router = createAppRouter(createMemoryHistory())
  const w = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  wrapper = w
  await router.push('/trips/tokyoTrip_42/my-items')
  await router.push('/trips/tokyoTrip_42/my-items/new')
  await flushPromises()
  const label = (text: string) => w.findAll('label').find((l) => l.text().startsWith(text))!
  await w.get(`#${label('무엇을 챙기나요?').attributes('for')}`).setValue('보조배터리')
  // 위험 품목이면 위치를 비우므로 그 뒤에 고른다(#803).
  await vi.waitFor(() => expect(w.text()).toContain('어디에 넣을지 골라 주세요'))
  await label('위탁').get('input').setValue(true)
  await vi.waitFor(() => expect(trigger(w)).toBeDefined())
  return { w, router }
}

const trigger = (w: VueWrapper) => w.findAll('button').find((b) => b.text() === '관련 규정 보기')
const dialog = (w: VueWrapper) => w.find('[role="dialog"]')

async function openDetail() {
  const opened = await open()
  await trigger(opened.w)!.trigger('click')
  await flushPromises()
  return opened
}

describe('반입 규정 상세', () => {
  it('관련 규정 보기를 누르면 품목, 판정, 사유, 적용 조건, 출처를 보인다', async () => {
    const { w } = await openDetail()
    const text = dialog(w).text()
    for (const part of [
      '보조배터리',
      '위탁에 넣을 수 없어요',
      '위탁 수하물에 넣을 수 없어요',
      '국제선',
      '내가 운반하는 짐',
      '2026-12-23',
      '국내선·국제선 공통 규정만 확인해요. 항공사·경유지·세관 기준은 포함하지 않아요.',
    ])
      expect(text).toContain(part)
    const link = dialog(w).get('a')
    expect(link.text()).toBe('공식 규정 보기 (새 탭)')
    expect(link.attributes('href')).toContain('korea.kr')
    expect(link.attributes('target')).toBe('_blank')
  })

  it('국내 여행이면 국내선이라고 쓴다', async () => {
    const home: Schemas['TripHomeResponse'] = mockTripHome('tokyoTrip_42')
    home.trip.route = 'DOMESTIC'
    server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
    const { w } = await openDetail()
    expect(dialog(w).get('dl').text()).toContain('국내선')
  })

  it('겹친 사유와 서로 다른 출처를 모두 보인다', async () => {
    const a = { sourceUrl: 'https://example.com/a', effectiveDate: '2026-12-01' }
    const b = { sourceUrl: 'https://example.com/b', effectiveDate: '2026-12-02' }
    checkedIs({
      ...a,
      note: '위탁 금지',
      reasons: [
        reason('INVALID_LOCATION', { ...a, note: '위탁 금지' }),
        reason('QUANTITY_EXCEEDED', { ...b, note: '1인 2개', totalQuantity: 3, maxQuantity: 2 }),
      ],
    })
    const { w } = await openDetail()
    expect(dialog(w).text()).toContain('이 위치에는 넣을 수 없어요.')
    expect(dialog(w).text()).toContain('내 짐을 합치면 3개로, 허용 수량은 2개예요.')
    expect(
      dialog(w)
        .findAll('a')
        .map((link) => link.attributes('href')),
    ).toEqual([a.sourceUrl, b.sourceUrl])
  })

  it('적용 범위를 모르면 확인하지 못했다고 알리고, 출처가 없으면 링크 없이 확인 전이라고 쓴다', async () => {
    checkedIs({ result: 'NEEDS_REVIEW', reasons: [reason('OUT_OF_SCOPE')] })
    const { w } = await openDetail()
    const text = dialog(w).text()
    expect(text).toContain('확인 필요')
    expect(text).toContain('이 규정이 내 여행에 적용되는지 확인하지 못했어요.')
    expect(text).toContain('확인 전')
    expect(dialog(w).find('a').exists()).toBe(false)
  })

  it('열려 있는 동안 뒤 화면을 막고, 닫으면 입력과 포커스가 그대로 돌아온다', async () => {
    const { w } = await openDetail()
    expect(w.get('main').attributes('inert')).toBeDefined()
    expect(document.activeElement?.getAttribute('aria-label')).toBe('닫기')
    await dialog(w).get('button[aria-label="닫기"]').trigger('click')
    await flushPromises()
    expect(dialog(w).exists()).toBe(false)
    expect(w.get('main').attributes('inert')).toBeUndefined()
    expect(document.activeElement).toBe(trigger(w)!.element)
    expect(w.get<HTMLInputElement>('main input').element.value).toBe('보조배터리')
  })

  it('모르는 정보를 알리고, 입력 버튼은 상세를 닫고 조건 시트를 연다', async () => {
    const { w } = await open()
    await w
      .findAll('label')
      .find((l) => l.text() === '기내')!
      .get('input')
      .setValue(true)
    await vi.waitFor(() => expect(w.text()).toContain('추가 정보 필요'))
    await trigger(w)!.trigger('click')
    await flushPromises()
    expect(dialog(w).text()).toContain('필요 정보정격 용량 · 수량')
    const edit = dialog(w)
      .findAll('button')
      .find((b) => b.text() === '배터리 정보 입력')
    await edit!.trigger('click')
    await flushPromises()
    expect(w.findAll('[role="dialog"]')).toHaveLength(1)
    expect(dialog(w).text()).toContain('반입 조건 확인')
    expect(dialog(w).element.contains(document.activeElement)).toBe(true)
  })

  it('물을 조건이 없으면 필요 정보와 입력 버튼을 두지 않는다', async () => {
    server.use(http.post('*/api/trips/:tripId/item-validations', () => HttpResponse.error()))
    const { w } = await openDetail()
    expect(dialog(w).text()).not.toContain('필요 정보')
  })

  it('Esc로 닫는다', async () => {
    const { w } = await openDetail()
    await dialog(w).trigger('keydown', { key: 'Escape' })
    expect(dialog(w).exists()).toBe(false)
  })

  it('뒤로 가기는 입력 화면을 떠나지 않고 상세만 닫는다', async () => {
    const { w, router } = await openDetail()
    router.back()
    await vi.waitFor(() => expect(dialog(w).exists()).toBe(false))
    expect(router.currentRoute.value.name).toBe('my-item-create')
    expect(w.get<HTMLInputElement>('main input').element.value).toBe('보조배터리')
  })

  it('여행방을 찾을 수 없으면 상세에 갇히지 않고 내 여행으로 간다', async () => {
    const { w, router } = await open()
    server.use(
      http.get('*/api/trips/:tripId', () =>
        HttpResponse.json({ code: 'TRIP_NOT_FOUND', message: '없는 여행이에요.' }, { status: 404 }),
      ),
    )
    await trigger(w)!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.params.tripId).toBeUndefined())
  })
})
