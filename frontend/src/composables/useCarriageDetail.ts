import { computed, nextTick, ref, watch, type Ref } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useStayed } from './useStayed'
import { useTripErrorHandler } from './useTripErrorHandler'

/**
 * 짐 추가·수정 위에 여는 반입 규정 상세(R06). 입력하던 내용을 잃지 않게 라우트가 아니라 화면 위에 덮는다.
 * 뒤로 가기는 화면을 떠나지 않고 상세만 닫는다. 안내(`available`)가 사라지면 같이 닫힌다.
 * 노선은 내 짐 응답에 없어 열 때 여행방에서 읽는다. 읽지 못하면 노선 없이 보인다.
 */
export function useCarriageDetail(
  tripId: Ref<string>,
  available: () => boolean,
  opener: Readonly<Ref<{ focus: () => void } | null>>,
) {
  const handleError = useTripErrorHandler()
  const trackStay = useStayed()
  const requested = ref(false)
  const route = ref<components['schemas']['TripSummary']['route'] | null>(null)
  const open = computed(() => requested.value && available())

  watch(open, (now) => {
    if (now) return
    requested.value = false
    // 뒤 화면의 inert가 풀린 다음에 누른 버튼으로 돌려준다.
    void nextTick(() => opener.value?.focus())
  })

  async function show() {
    const id = tripId.value
    const stayed = trackStay()
    requested.value = true
    route.value = null
    try {
      const { trip } = await call(api.GET('/trips/{tripId}', { params: { path: { tripId: id } } }))
      if (stayed()) route.value = trip.route
    } catch (error) {
      // 짐 수정의 `tripId`는 화면을 떠나도 그대로라 방으로는 가릴 수 없다(#800).
      if (stayed()) handleError(error)
    }
  }
  const close = () => (requested.value = false)

  // 다른 여행방이나 내 여행으로 보내는 이동(없는 여행방 등)은 막지 않는다.
  onBeforeRouteLeave((to) => {
    if (!open.value || to.params.tripId !== tripId.value) return
    close()
    return false
  })

  return { open, route, show, close }
}
