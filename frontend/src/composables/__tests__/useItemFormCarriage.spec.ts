import { describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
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
})
