import { ref, watch, type Ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'

export type MyItems = components['schemas']['MyItemsResponse']

/** 내 짐 응답. 불러오기 전과 실패했을 때는 null이다. 5초 새로고침은 S8에서 붙인다. */
export function useMyItems(tripId: Ref<number>) {
  const myItems = ref<MyItems | null>(null)
  const handleError = useTripErrorHandler()

  // 다른 방으로 옮기면 앞 방 응답은 버린다(useTripHome과 같다).
  watch(
    tripId,
    async (id, _, onCleanup) => {
      let active = true
      onCleanup(() => {
        active = false
      })
      myItems.value = null
      try {
        const response = await call(
          api.GET('/trips/{tripId}/me/items', { params: { path: { tripId: id } } }),
        )
        if (active && id === tripId.value) myItems.value = response
      } catch (error) {
        if (active && id === tripId.value) handleError(error)
      }
    },
    { immediate: true },
  )
  return { myItems }
}
