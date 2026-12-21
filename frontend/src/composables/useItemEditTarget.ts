import { onScopeDispose, ref } from 'vue'
import { useRoute } from 'vue-router'

/** 편집 화면을 열 때의 대상을 고정하고 화면이 끝난 뒤 도착한 응답을 가려낸다(#149). */
export function useItemEditTarget() {
  const route = useRoute()
  const { name, params } = route
  const target = { tripId: String(params.tripId), itemId: Number(params.itemId) }
  let active = true

  onScopeDispose(() => {
    active = false
  })

  return {
    target,
    tripId: ref(target.tripId),
    isCurrent: () =>
      active &&
      route.name === name &&
      route.params.tripId === params.tripId &&
      route.params.itemId === params.itemId,
  }
}
