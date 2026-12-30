import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { rememberRoom } from '@/utils/betaEvents'
import { usePolling } from './usePolling'
import { useTripErrorHandler } from './useTripErrorHandler'
import { useTripOffline } from './useTripOffline'

export type MyItems = components['schemas']['MyItemsResponse']

/**
 * 내 짐 응답. 불러오기 전과 처음 불러오다 실패했을 때는 null이다. poll이면 보이는 동안 5초마다 다시 부른다(S9).
 * 폼 화면은 고치는 내용을 덮지 않게 다시 부르지 않는다(ADR 0005, fe_log 12/13).
 */
export function useMyItems(tripId: Ref<string>, { poll = false } = {}) {
  const myItems = ref<MyItems | null>(null)
  const handleError = useTripErrorHandler()
  const showOffline = useTripOffline()

  // useTripHome과 같다. 다른 방으로 옮기면 앞 방 응답은 버리고, 같은 방에서 겹치면
  // 마지막으로 보낸 요청의 응답만 쓴다(#152). keep이면 보이는 내용을 두고 다시 부른다.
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
    if (!keep) myItems.value = null
    try {
      const response = await call(
        api.GET('/trips/{tripId}/me/items', { params: { path: { tripId: id } } }),
      )
      rememberRoom(id, response.betaCohort)
      if (request === latest && id === tripId.value) myItems.value = response
    } catch (error) {
      if (request !== latest || id !== tripId.value) return
      if (myItems.value === null && showOffline(error)) return
      handleError(error)
    } finally {
      loading -= 1
    }
  }

  watch(tripId, (id) => load(id), { immediate: true })
  if (poll) usePolling(() => load(tripId.value, true), { busy: () => loading > 0 })
  return { myItems, reload: () => load(tripId.value, true) }
}
