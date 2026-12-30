import { trackBeta } from '@/utils/betaEvents'
import { reactive, type Ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useToastStore } from '@/stores/useToastStore'
import { useStayed } from './useStayed'
import { useTripErrorHandler } from './useTripErrorHandler'

type Item = components['schemas']['ItemResponse']

/** 서버 문구를 띄우고 다시 불러 최신 목록으로 맞추는 오류. 나머지는 공통 처리로 넘긴다. */
const RELOAD_ON: ReadonlySet<string> = new Set([
  'SHARED_ITEM_ASSIGNEE_CONFLICT',
  'FORBIDDEN', // 공용 짐을 그 사이 다른 멤버가 맡았다
  'ITEM_VERSION_CONFLICT',
  'ITEM_NOT_FOUND',
])

/**
 * 짐 체크(S8). 누르면 바로 그 값으로 보이고, 요청이 끝나면 화면의 GET을 다시 불러 서버 값으로 맞춘다.
 * 진행률·홈의 챙김 수처럼 서버가 계산하는 값도 함께 맞추려고 응답 한 줄 대신 다시 부른다.
 * 다시 불러올 때까지는 누른 값을 둬서, 그 사이에 온 5초 새로고침이 상자를 되돌리지 않는다.
 * 실패하면 토스트를 띄우고 서버 값으로 돌아간다. 공용 짐은 받아 둔 version을 함께 보낸다(api.md).
 */
export function useItemCheck(tripId: Ref<string>, reload: () => Promise<void>) {
  const toast = useToastStore()
  const handleError = useTripErrorHandler()
  const trackStay = useStayed()
  /** 요청 중이거나 다시 불러오는 중인 짐의 누른 값. */
  const pressed = reactive(new Map<number, boolean>())

  /** 누른 값을 반영한 짐. 목록·진행률은 이 값으로 그린다. */
  function shown<T extends Item>(item: T): T {
    const checked = pressed.get(item.id)
    return checked === undefined ? item : { ...item, checked }
  }

  async function toggle(item: Item, checked: boolean) {
    if (pressed.has(item.id)) return
    pressed.set(item.id, checked)
    const id = tripId.value
    const stayed = trackStay()
    try {
      await call(
        api.POST('/trips/{tripId}/items/{itemId}/check', {
          params: { path: { tripId: id, itemId: item.id } },
          body: item.category === 'SHARED' ? { checked, version: item.version } : { checked },
        }),
      )
      // 잘못 눌러 푼 것까지 챙긴 행동으로 세지 않는다.
      if (checked) trackBeta({ name: 'item_checked', tripId: id })
    } catch (error) {
      if (!(error instanceof ApiError) || !RELOAD_ON.has(error.code)) {
        pressed.delete(item.id)
        return handleError(error, stayed())
      }
      toast.show(error.message)
    }
    try {
      await reload()
    } finally {
      pressed.delete(item.id)
    }
  }

  return { shown, toggle }
}
