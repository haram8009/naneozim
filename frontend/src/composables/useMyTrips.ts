import { onScopeDispose, ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { usePolling } from './usePolling'
import { useTripErrorHandler } from './useTripErrorHandler'

export type MyTrip = components['schemas']['MyTrip']

/** 참여 중인 여행방. 불러오기 전과 처음 불러오다 실패했을 때는 null이다. 보이는 동안 5초마다 다시 부른다(ADR 0005). */
export function useMyTrips() {
  const trips = ref<MyTrip[] | null>(null)
  const handleError = useTripErrorHandler()

  // 마지막으로 보낸 요청의 응답만 쓴다. 화면을 떠나면 보낸 요청의 응답도 버린다.
  let latest = 0
  onScopeDispose(() => {
    latest += 1
  })
  let loading = 0
  async function load() {
    const request = ++latest
    loading += 1
    try {
      const response = await call(api.GET('/me/trips'))
      if (request === latest) trips.value = response.trips
    } catch (error) {
      if (request === latest) handleError(error)
    } finally {
      loading -= 1
    }
  }

  void load()
  usePolling(load, { busy: () => loading > 0 })
  return { trips }
}
