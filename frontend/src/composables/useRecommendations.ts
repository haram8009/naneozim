import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { api, ApiError, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { trackPacking } from '@/utils/betaEvents'

type Rows = components['schemas']['ItemRecommendationRequest']['rows']
let sequence = 0

export function useRecommendations(tripId: Ref<string>, choosing: Ref<boolean>) {
  const suggestions = ref<components['schemas']['ItemRecommendation'][]>([])
  const busy = ref(false)
  const pending = ref(false)
  watch([pending, choosing, busy, suggestions], () => {
    if (!pending.value || choosing.value || busy.value || suggestions.value.length) return
    pending.value = false
    void decide([])
  })
  const handleError = useTripErrorHandler()
  const toast = useToastStore()
  let room = 0
  let operation = ''
  onScopeDispose(() => {
    room++
  })
  watch(tripId, () => {
    room++
    pending.value = false
    suggestions.value = []
    busy.value = false
  })
  // 빈 rows는 이 방의 즉시 추천을 한 기기에서만 받는다. 폴링으로 반복하지 않는다.
  async function decide(rows: Rows) {
    if (busy.value) return
    const sent = room
    const saving = rows.some((r) => r.action === 'SAVE')
    if (!rows.length) {
      operation = 'recommendation-' + ++sequence
      trackPacking({ name: 'suggestion_requested' }, operation)
    }
    if (saving) trackPacking({ name: 'suggestion_chosen' }, operation)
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
      if (saving) {
        trackPacking({ name: 'suggestion_saved' }, operation)
        toast.show('자주 챙기는 짐에 저장했어요.')
      }
    } catch (error) {
      if (sent !== room) return
      if (error instanceof ApiError && error.code === 'INVALID_INPUT') suggestions.value = []
      handleError(error)
    } finally {
      if (sent === room) busy.value = false
    }
  }
  const shown = () => trackPacking({ name: 'suggestion_shown' }, operation)
  return { suggestions, busy, pending, decide, shown }
}
