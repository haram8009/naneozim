import { ref, watch, type Ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useToastStore } from '@/stores/useToastStore'
import { useTripErrorHandler } from './useTripErrorHandler'

export type MemberItems = components['schemas']['MemberItemsResponse']

/**
 * 다른 멤버의 짐 응답. 불러오기 전과 실패했을 때는 null이다. 5초 새로고침은 S8·S9에서 붙인다.
 * 그 방의 멤버가 아니면(나간 멤버 등) 404 `NOT_FOUND`라 토스트와 홈으로 간다(log 12/13 '다른 멤버의 짐 · 나간 멤버').
 */
export function useMemberItems(tripId: Ref<number>, memberId: Ref<number>) {
  const memberItems = ref<MemberItems | null>(null)
  const router = useRouter()
  const toast = useToastStore()
  const handleError = useTripErrorHandler()

  // 다른 방·멤버로 옮기면 앞 응답은 버린다(useMyItems와 같다).
  watch(
    [tripId, memberId],
    async ([trip, member], _, onCleanup) => {
      let active = true
      onCleanup(() => {
        active = false
      })
      memberItems.value = null
      try {
        const response = await call(
          api.GET('/trips/{tripId}/members/{memberId}/items', {
            params: { path: { tripId: trip, memberId: member } },
          }),
        )
        if (active) memberItems.value = response
      } catch (error) {
        if (!active) return
        if (error instanceof ApiError && error.code === 'NOT_FOUND') {
          toast.show('멤버를 찾을 수 없어요.')
          void router.replace({ name: 'trip-home', params: { tripId: trip } })
        } else {
          handleError(error)
        }
      }
    },
    { immediate: true },
  )
  return { memberItems }
}
