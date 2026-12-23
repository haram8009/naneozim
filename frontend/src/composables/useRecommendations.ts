import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { api, ApiError, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'

type Rows = components['schemas']['ItemRecommendationRequest']['rows']

export function useRecommendations(tripId: Ref<string>) {
  const suggestions = ref<components['schemas']['ItemRecommendation'][]>([])
  const busy = ref(false)
  const handleError = useTripErrorHandler()
  const toast = useToastStore()
  let room = 0
  onScopeDispose(() => {
    room++
  })
  watch(tripId, () => {
    room++
    suggestions.value = []
    busy.value = false
  })
  // 빈 rows는 이 방의 즉시 추천을 한 기기에서만 받는다. 폴링으로 반복하지 않는다.
  async function decide(rows: Rows) {
    if (busy.value) return
    const sent = room
    busy.value = true
    try {
      const result = await call(
        api.POST('/trips/{tripId}/me/item-recommendations', {
          params: { path: { tripId: tripId.value } },
          body: { rows },
        }),
      )
      if (sent !== room) return
      suggestions.value = result.items
      if (rows.some((r) => r.action === 'SAVE')) toast.show('자주 챙기는 짐에 저장했어요.')
    } catch (error) {
      if (sent !== room) return
      if (error instanceof ApiError && error.code === 'INVALID_INPUT') suggestions.value = []
      handleError(error)
    } finally {
      if (sent === room) busy.value = false
    }
  }
  return { suggestions, busy, claim: () => decide([]), decide }
}
