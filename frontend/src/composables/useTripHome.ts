import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { rememberRoom } from '@/utils/betaEvents'
import { usePolling } from './usePolling'
import { useTripErrorHandler } from './useTripErrorHandler'
import { useTripOffline } from './useTripOffline'

export type TripHome = components['schemas']['TripHomeResponse']

/**
 * 여행방 홈 응답. 불러오기 전과 처음 불러오다 실패했을 때는 null이다. poll이면 보이는 동안 5초마다 다시 부른다(S9).
 * 폼 화면은 고치는 내용을 덮지 않게 다시 부르지 않는다(ADR 0005, fe_log 12/13).
 * paused가 참이면 5초 새로고침과 탭 복귀 조회를 건너뛴다(방을 나가는 중 등).
 */
export function useTripHome(
  tripId: Ref<string>,
  {
    recordVisit = false,
    poll = false,
    paused = () => false,
  }: { recordVisit?: boolean; poll?: boolean; paused?: () => boolean } = {},
) {
  const home = ref<TripHome | null>(null)
  const handleError = useTripErrorHandler()
  const showOffline = useTripOffline()

  // 다른 방으로 옮기면 앞 방 응답은 버린다. 늦게 와도, 새 방이 실패해도 앞 방을 보이지 않는다.
  // keep이면 보이는 내용을 두고 다시 부른다(담당자를 정한 뒤 등). 실패하면 앞 응답을 그대로 둔다.
  // 마지막으로 보낸 요청의 응답만 쓴다. 화면을 떠나면 보낸 요청의 응답도 버린다.
  let latest = 0
  /** 화면을 떠난 뒤 온 응답이 다시 부르면 방이 `undefined`라 404가 오고 보던 화면을 옮긴다(#800). */
  let left = false
  onScopeDispose(() => {
    latest += 1
    left = true
  })
  /** 끝나지 않은 조회 수. 체크 뒤 다시 부르는 동안 5초 새로고침이 그 응답을 버리지 않게 한다. */
  let loading = 0
  async function load(id: string, keep = false) {
    if (left) return
    const request = ++latest
    loading += 1
    if (!keep) home.value = null
    const params = { path: { tripId: id } }
    try {
      const response = await call(api.GET('/trips/{tripId}', { params }))
      rememberRoom(id, response.trip.betaCohort)
      if (request !== latest || id !== tripId.value) return
      home.value = response
      // 실제로 홈을 열 때만 기록한다. 응답을 기다리지 않고 기록 실패는 조용히 넘긴다(#153).
      if (recordVisit && !keep) {
        void call(api.POST('/trips/{tripId}/visits', { params })).catch(() => undefined)
      }
    } catch (error) {
      if (request !== latest || id !== tripId.value) return
      if (home.value === null && showOffline(error)) return
      handleError(error)
    } finally {
      loading -= 1
    }
  }

  watch(tripId, (id) => load(id), { immediate: true })
  if (poll) {
    usePolling(() => (paused() ? undefined : load(tripId.value, true)), {
      busy: () => loading > 0 || paused(),
    })
  }
  return { home, reload: () => load(tripId.value, true) }
}
