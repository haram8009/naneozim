import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { usePolling } from './usePolling'
import { useTripErrorHandler } from './useTripErrorHandler'

export type Expenses = components['schemas']['ExpenseListResponse']

/**
 * 경비 화면 응답(지출 목록, 여행 금액, 정산). 불러오기 전과 처음 불러오다 실패했을 때는 null이다.
 * 보이는 동안 5초마다 다시 부른다(ADR 0005, log '화면별 새로고침').
 */
export function useExpenses(tripId: Ref<number>) {
  const expenses = ref<Expenses | null>(null)
  const handleError = useTripErrorHandler()

  // useMyItems와 같다. 다른 방으로 옮기면 앞 방 응답은 버리고, 겹치면 마지막 요청의 응답만 쓴다.
  let latest = 0
  onScopeDispose(() => {
    latest += 1
  })
  let loading = 0
  async function load(id: number, keep = false) {
    const request = ++latest
    loading += 1
    if (!keep) expenses.value = null
    try {
      const response = await call(
        api.GET('/trips/{tripId}/expenses', { params: { path: { tripId: id } } }),
      )
      if (request === latest && id === tripId.value) expenses.value = response
    } catch (error) {
      if (request === latest && id === tripId.value) handleError(error)
    } finally {
      loading -= 1
    }
  }

  watch(tripId, (id) => load(id), { immediate: true })
  usePolling(() => load(tripId.value, true), { busy: () => loading > 0 })
  return { expenses, reload: () => load(tripId.value, true) }
}
