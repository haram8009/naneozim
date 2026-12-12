import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'

export type TripHome = components['schemas']['TripHomeResponse']

/** 여행방 홈 응답. 불러오기 전과 실패했을 때는 null이다. 5초 새로고침은 S8·S9에서 붙인다. */
export function useTripHome(tripId: Ref<number>) {
  const home = ref<TripHome | null>(null)
  const handleError = useTripErrorHandler()

  // 다른 방으로 옮기면 앞 방 응답은 버린다. 늦게 와도, 새 방이 실패해도 앞 방을 보이지 않는다.
  // keep이면 보이는 내용을 두고 다시 부른다(담당자를 정한 뒤 등). 실패하면 앞 응답을 그대로 둔다.
  // 마지막으로 보낸 요청의 응답만 쓴다. 화면을 떠나면 보낸 요청의 응답도 버린다.
  let latest = 0
  onScopeDispose(() => {
    latest += 1
  })
  async function load(id: number, keep = false) {
    const request = ++latest
    if (!keep) home.value = null
    try {
      const response = await call(api.GET('/trips/{tripId}', { params: { path: { tripId: id } } }))
      if (request === latest && id === tripId.value) home.value = response
    } catch (error) {
      if (request === latest && id === tripId.value) handleError(error)
    }
  }

  watch(tripId, (id) => load(id), { immediate: true })
  return { home, reload: () => load(tripId.value, true) }
}
