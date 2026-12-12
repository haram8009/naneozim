import { ref, watch, type Ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'

export type TripHome = components['schemas']['TripHomeResponse']

/** 여행방 홈 응답. 불러오기 전과 실패했을 때는 null이다. 5초 새로고침은 S8·S9에서 붙인다. */
export function useTripHome(tripId: Ref<number>) {
  const home = ref<TripHome | null>(null)
  const handleError = useTripErrorHandler()

  // 다른 방으로 옮기면 앞 방 응답은 버린다. 늦게 와도, 새 방이 실패해도 앞 방을 보이지 않는다.
  watch(
    tripId,
    async (id, _, onCleanup) => {
      let active = true
      onCleanup(() => {
        active = false
      })
      home.value = null
      try {
        const response = await call(
          api.GET('/trips/{tripId}', { params: { path: { tripId: id } } }),
        )
        if (active && id === tripId.value) home.value = response
      } catch (error) {
        if (active && id === tripId.value) handleError(error)
      }
    },
    { immediate: true },
  )
  return { home }
}
