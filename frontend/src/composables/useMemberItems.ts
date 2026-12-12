import { ref, watch, type Ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useToastStore } from '@/stores/useToastStore'
import { useTripErrorHandler } from './useTripErrorHandler'

export type MemberItems = components['schemas']['MemberItemsResponse']

/**
 * 다른 멤버의 짐 응답과 그 멤버의 이름. 불러오기 전과 실패했을 때는 null이다.
 * 짐 응답에 이름이 없어 홈 응답에서 찾는다. 두 요청을 함께 보내고 오류는 한 번만 처리한다.
 * 그 방의 멤버가 아니면(나간 멤버 등) 404 `NOT_FOUND`라 토스트와 홈으로 간다. 홈 멤버 목록에 없을 때도 같다
 * (log 12/13 '다른 멤버의 짐 · 나간 멤버'). 5초 새로고침은 S8·S9에서 붙인다.
 */
export function useMemberItems(tripId: Ref<number>, memberId: Ref<number>) {
  const memberItems = ref<MemberItems | null>(null)
  const memberName = ref<string | null>(null)
  const router = useRouter()
  const toast = useToastStore()
  const handleError = useTripErrorHandler()

  function memberGone(trip: number) {
    toast.show('멤버를 찾을 수 없어요.')
    void router.replace({ name: 'trip-home', params: { tripId: trip } })
  }

  // 다른 방·멤버로 옮기면 앞 응답은 버린다(useMyItems와 같다).
  watch(
    [tripId, memberId],
    async ([trip, member], _, onCleanup) => {
      let active = true
      onCleanup(() => {
        active = false
      })
      memberItems.value = null
      memberName.value = null
      try {
        const [items, home] = await Promise.all([
          call(
            api.GET('/trips/{tripId}/members/{memberId}/items', {
              params: { path: { tripId: trip, memberId: member } },
            }),
          ),
          call(api.GET('/trips/{tripId}', { params: { path: { tripId: trip } } })),
        ])
        if (!active) return
        const name = home.members.find((m) => m.memberId === member)?.name
        if (name === undefined) return memberGone(trip)
        memberItems.value = items
        memberName.value = name
      } catch (error) {
        if (!active) return
        if (error instanceof ApiError && error.code === 'NOT_FOUND') memberGone(trip)
        else handleError(error)
      }
    },
    { immediate: true },
  )
  return { memberItems, memberName }
}
