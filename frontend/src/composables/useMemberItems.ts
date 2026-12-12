import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useToastStore } from '@/stores/useToastStore'
import { usePolling } from './usePolling'
import { useTripErrorHandler } from './useTripErrorHandler'

export type MemberItems = components['schemas']['MemberItemsResponse']

/**
 * 다른 멤버의 짐 응답과 그 멤버의 이름. 불러오기 전과 처음 불러오다 실패했을 때는 null이다.
 * - 짐 응답에 이름이 없어 처음에는 홈 응답과 함께 부르고 오류는 한 번만 처리한다.
 * - 보이는 동안 5초마다 짐만 다시 부르고 이름은 그대로 쓴다(log 12/09 '화면별 새로고침', ADR 0005).
 *   같은 멤버에서 겹치면 마지막으로 보낸 요청의 응답만 쓴다(#152).
 * - 그 방의 멤버가 아니면(나간 멤버 등) 404 `NOT_FOUND`라 토스트와 홈으로 간다. 홈 멤버 목록에 없을 때도 같다
 *   (log 12/13 '다른 멤버의 짐 · 나간 멤버').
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

  function getItems(trip: number, member: number) {
    return call(
      api.GET('/trips/{tripId}/members/{memberId}/items', {
        params: { path: { tripId: trip, memberId: member } },
      }),
    )
  }

  let latest = 0
  onScopeDispose(() => {
    latest += 1
  })
  /** refresh면 보이는 내용을 두고 짐만 다시 부른다. */
  async function load(trip: number, member: number, refresh = false) {
    const request = ++latest
    const current = () => request === latest && trip === tripId.value && member === memberId.value
    if (!refresh) {
      memberItems.value = null
      memberName.value = null
    }
    try {
      if (refresh) {
        const items = await getItems(trip, member)
        if (current()) memberItems.value = items
        return
      }
      const [items, home] = await Promise.all([
        getItems(trip, member),
        call(api.GET('/trips/{tripId}', { params: { path: { tripId: trip } } })),
      ])
      if (!current()) return
      const name = home.members.find((m) => m.memberId === member)?.name
      if (name === undefined) return memberGone(trip)
      memberItems.value = items
      memberName.value = name
    } catch (error) {
      if (!current()) return
      if (error instanceof ApiError && error.code === 'NOT_FOUND') memberGone(trip)
      else handleError(error)
    }
  }

  // 다른 방·멤버로 옮기면 앞 응답은 버린다.
  watch([tripId, memberId], ([trip, member]) => load(trip, member), { immediate: true })
  // 처음 불러오기가 실패했으면 이름부터 다시 부른다.
  usePolling(() => load(tripId.value, memberId.value, memberName.value !== null))
  return { memberItems, memberName }
}
