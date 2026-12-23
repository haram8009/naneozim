import { describe, expect, it, vi } from 'vitest'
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
    const { choose, notice } = scope.run(() => useItemFormCarriage(ref('okinawaTrip_7'), form))!
    choose({ catalogItemId: 2301, name: '보조배터리' }, false)
    await vi.waitFor(() =>
      expect(notice.value).toEqual({ kind: 'blocked', text: '수량을 1개 줄여 주세요' }),
    )
    scope.stop()
  })
})
