import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { http, HttpResponse } from 'msw'
import { mockCarriagePreview } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { useItemFormCarriage } from '../useCarriagePreview'
import type { ItemFormValue } from '@/utils/itemForm'

vi.mock('../useTripErrorHandler', () => ({
  useTripErrorHandler: () => vi.fn<(error: unknown) => void>(),
}))

describe('useItemFormCarriage', () => {
  it('이름 확인 꺼짐은 이름을 바꿔도 남고, 다른 여행방으로 바뀌면 잊는다', async () => {
    const tripId = ref('okinawaTrip_7')
    const form = ref<ItemFormValue>({
      name: '배터리',
      quantity: 1,
      weightText: '',
      category: 'PERSONAL',
      location: null,
    })
    const scope = effectScope()
    const { catalogOff } = scope.run(() => useItemFormCarriage(tripId, form))!
    catalogOff.value = true
    form.value.name = '배터리팩'
    await nextTick()
    expect(catalogOff.value).toBe(true)
    tripId.value = 'osakaTrip_43'
    await nextTick()
    expect(catalogOff.value).toBe(false)
    scope.stop()
  })

  it('고른 품목이 수량을 넘으면 위치가 아니라 줄일 개수를 알린다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', () =>
        HttpResponse.json(mockCarriagePreview('보조배터리', 3)),
      ),
    )
    const form = ref<ItemFormValue>({
      name: '배터리',
      quantity: 2,
      weightText: '',
      category: 'PERSONAL',
      location: 'CABIN',
    })
    const scope = effectScope()
    const { choose, notice, blockedLocations } = scope.run(() =>
      useItemFormCarriage(ref('okinawaTrip_7'), form),
    )!
    choose({ catalogItemId: 2301, name: '보조배터리' }, false)
    await vi.waitFor(() =>
      expect(notice.value).toEqual({ kind: 'blocked', text: '수량을 1개 줄여 주세요' }),
    )
    // 수량은 줄이면 되므로 위치를 막힌 것으로 보이지 않는다. 위탁은 수량과 관계없이 금지다.
    expect(blockedLocations.value).toEqual(['CHECKED'])
    scope.stop()
  })
})

describe('useItemFormCarriage · 예상 무게의 우선순위', () => {
  let stop = () => {}
  afterEach(() => stop())

  /** `배터리`는 사전에 없고 `카메라`는 500 g이다(가짜 응답). `ai`는 자동 분석이 준 무게다. */
  function start(value: Partial<ItemFormValue> = {}, fillEmpty = true) {
    const form = ref<ItemFormValue>({
      name: '배터리',
      quantity: 1,
      weightText: '',
      category: 'PERSONAL',
      location: null,
      ...value,
    })
    const ai = ref<number | null>(null)
    const previews: string[] = []
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', ({ request }) => {
        const name = new URL(request.url).searchParams.get('name')!
        previews.push(name)
        return HttpResponse.json(mockCarriagePreview(name))
      }),
    )
    const scope = effectScope()
    stop = () => scope.stop()
    const carriage = scope.run(() =>
      useItemFormCarriage(ref('okinawaTrip_7'), form, {
        aiWeightG: () => ai.value,
        fillEmpty: () => fillEmpty,
      }),
    )!
    return { form, ai, previews, ...carriage }
  }
  const settle = () => new Promise((resolve) => setTimeout(resolve, 30))

  it('사전에 없으면 AI 무게를 예상으로 채우고, 수량만 바꿔 다시 미리 봐도 남긴다', async () => {
    const c = start()
    await vi.waitFor(() => expect(c.previews).toHaveLength(1))
    c.ai.value = 180
    await nextTick()
    expect(c.form.value.weightText).toBe('180')
    expect(c.estimated.value).toBe(true)
    c.form.value.quantity = 2
    await vi.waitFor(() => expect(c.previews).toHaveLength(2))
    await settle()
    expect(c.form.value.weightText).toBe('180')
    expect(c.estimated.value).toBe(true)
  })

  it('사전 무게가 AI 무게보다 앞선다', async () => {
    const c = start({ name: '카메라' })
    c.ai.value = 180
    await nextTick()
    expect(c.form.value.weightText).toBe('180')
    await vi.waitFor(() => expect(c.form.value.weightText).toBe('500'))
    c.ai.value = 190
    await nextTick()
    expect(c.form.value.weightText).toBe('500')
  })

  it('직접 넣은 무게는 늦게 온 AI 무게로 덮지 않고 예상이 아니다', async () => {
    const c = start()
    c.form.value.weightText = '300'
    c.ai.value = 180
    await settle()
    expect(c.form.value.weightText).toBe('300')
    expect(c.estimated.value).toBe(false)
    expect(c.weightBody.value).toEqual({ weightG: 300 })
  })

  it('AI 무게를 고치면 직접 넣은 무게로 보낸다', async () => {
    const c = start()
    c.ai.value = 180
    await nextTick()
    c.form.value.weightText = '215'
    expect(c.estimated.value).toBe(false)
    expect(c.weightBody.value).toEqual({ weightG: 215 })
  })

  it('AI 무게를 그대로 두면 예상 무게라는 표시와 함께 보낸다', async () => {
    const c = start()
    c.ai.value = 180
    await nextTick()
    expect(c.weightBody.value).toEqual({ weightG: 180, weightEstimated: true })
  })

  it('사전 무게와 빈 칸은 보내지 않는다', async () => {
    const c = start({ name: '카메라' })
    expect(c.weightBody.value).toEqual({})
    await vi.waitFor(() => expect(c.form.value.weightText).toBe('500'))
    expect(c.weightBody.value).toEqual({})
  })

  it('고른 품목을 바꾸거나 잊으면 앞서 고른 품목의 무게를 남기지 않는다', async () => {
    const c = start()
    c.ai.value = 180
    await vi.waitFor(() => expect(c.nameCheck.value).toBe('unmatched'))
    c.choose({ catalogItemId: 2301, name: '보조배터리', unitWeightG: 200 }, false)
    await vi.waitFor(() => expect(c.previews).toContain('보조배터리'))
    await settle()
    c.choose({ catalogItemId: 2302, name: '카메라 배터리', unitWeightG: 80 }, false)
    expect(c.form.value.weightText).toBe('80')
    c.choose(null, false)
    expect(c.form.value.weightText).toBe('180')
    expect(c.weightBody.value).toEqual({ weightG: 180, weightEstimated: true })
  })

  it('이름을 바꾸면 예상 무게만 바로 비우고 직접 넣은 무게는 남긴다', async () => {
    const c = start()
    c.ai.value = 180
    await nextTick()
    c.ai.value = null
    c.form.value.name = '드론'
    await nextTick()
    expect(c.form.value.weightText).toBe('')
    c.form.value.weightText = '300'
    c.form.value.name = '드론 가방'
    await nextTick()
    expect(c.form.value.weightText).toBe('300')
  })

  it('짐 수정에서 사전에 없는 짐의 저장된 예상 무게는 미리보기가 와도 남고, 이름을 되돌리면 다시 채운다', async () => {
    const c = start()
    c.loadWeight({ name: '배터리', weightG: 180, weightEstimated: true })
    c.form.value = { ...c.form.value, weightText: '180' }
    await vi.waitFor(() => expect(c.previews).toHaveLength(1))
    await settle()
    expect(c.form.value.weightText).toBe('180')
    expect(c.estimated.value).toBe(true)
    expect(c.weightBody.value).toEqual({})
    c.form.value.name = '드론'
    await nextTick()
    expect(c.form.value.weightText).toBe('')
    c.form.value.name = '배터리'
    await vi.waitFor(() => expect(c.form.value.weightText).toBe('180'))
  })

  it('직접 넣은 무게가 있던 짐의 빈 칸은 AI 무게로도 채우지 않는다', async () => {
    const c = start({}, false)
    c.ai.value = 180
    await settle()
    expect(c.form.value.weightText).toBe('')
  })
})
