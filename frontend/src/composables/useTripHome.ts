import { ref, watch, type Ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'

export type TripHome = components['schemas']['TripHomeResponse']

/** 여행방 홈 응답. 불러오기 전과 실패했을 때는 null이다. 5초 새로고침은 S8·S9에서 붙인다. */
export function useTripHome(tripId: Ref<number>) {
  const home = ref<TripHome | null>(null)
  const handleError = useTripErrorHandler()

  async function load(id: number) {
    try {
      home.value = await call(api.GET('/trips/{tripId}', { params: { path: { tripId: id } } }))
    } catch (error) {
      handleError(error)
    }
  }

  watch(tripId, (id) => load(id), { immediate: true })
  return { home }
}
