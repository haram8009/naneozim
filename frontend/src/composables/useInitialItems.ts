import { onScopeDispose, ref, type Ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useToastStore } from '@/stores/useToastStore'
import { useTripErrorHandler } from './useTripErrorHandler'

type SuggestedItem = components['schemas']['SuggestedItem']

/**
 * 처음 개인 짐 고르기(AI·T, log 12/21). `check`로 아직 고르지 않았는지 묻고, 그렇다면 시트를 연다(`open`).
 * 닫으면 아무것도 보내지 않는다. 고르면 그 짐만 개인 짐이 된다(api.md 처음 짐 고르기).
 * 목적지는 시트의 칸 이름에 쓴다. 홈은 자기 응답의 목적지를 넘기고, 넘기지 않으면 고를 짐이 있을 때만 방을 불러 알아낸다.
 */
export function useInitialItems(tripId: Ref<number>, destination?: () => string | undefined) {
  const items = ref<SuggestedItem[]>([])
  const tripDestination = ref<string>()
  const open = ref(false)
  const sending = ref(false)
  const toast = useToastStore()
  const handleError = useTripErrorHandler()

  // 화면을 떠나거나 다시 물으면 앞 응답은 버린다.
  let latest = 0
  onScopeDispose(() => {
    latest += 1
  })

  /** 아직 고르지 않았으면 시트를 연다. 묻다가 실패하면 열지 않는다(화면은 자기 조회로 오류를 보인다). */
  async function check() {
    const request = ++latest
    const params = { path: { tripId: tripId.value } }
    try {
      const found = await call(api.GET('/trips/{tripId}/me/initial-items', { params }))
      if (!found.pending) {
        if (request === latest) open.value = false
        return
      }
      const known =
        destination?.() ?? (await call(api.GET('/trips/{tripId}', { params }))).trip.destination
      if (request !== latest) return
      items.value = found.items
      tripDestination.value = known
      open.value = true
    } catch (error) {
      if (request !== latest) return
      if (error instanceof ApiError && error.code === 'UNAUTHENTICATED') handleError(error)
    }
  }

  /** 보내는 동안은 닫지 않는다. */
  function close() {
    if (!sending.value) open.value = false
  }

  /** 고른 짐을 보낸다. 고를 수 없는 짐이 섞였으면(400) 문구를 띄우고 고를 짐을 다시 부른다. */
  async function choose(catalogItemIds: number[]): Promise<boolean> {
    if (sending.value) return false
    sending.value = true
    try {
      await call(
        api.POST('/trips/{tripId}/me/initial-items', {
          params: { path: { tripId: tripId.value } },
          body: { catalogItemIds },
        }),
      )
      open.value = false
      return true
    } catch (error) {
      if (error instanceof ApiError && error.code === 'INVALID_INPUT') {
        toast.show(error.message)
        void check()
      } else handleError(error)
      return false
    } finally {
      sending.value = false
    }
  }

  return { items, destination: tripDestination, open, sending, check, close, choose }
}
