import { computed, ref, type Ref } from 'vue'
import { defaultLocation, emptyItemForm, type ItemFormValue } from '@/utils/itemForm'
import type { MyItems } from './useMyItems'
import { ApiError, api, call, isAnswerLost } from '@/api/client'
import type { components } from '@/api/schema'
import { useToastStore } from '@/stores/useToastStore'
import { newIdempotencyKey } from '@/utils/expense'
import { withQuotedObject } from '@/utils/josa'
import { useTripErrorHandler } from './useTripErrorHandler'

type CreateItemRequest = components['schemas']['CreateItemRequest']

/**
 * 직접 고른 위치만 전송한다. 허용량이 늦게 도착해도 선택은 보존하고, 미선택 시 위험 품목·허용량 처리는 서버에 맡긴다.
 * `suggested`에는 서버가 저장할 위치(미리보기의 `defaultLocation`)를 넣는다. 고르기 전에는 그 위치를 보인다(#801).
 * null이면 위험 품목이라 비워 두고(S10, #803), 아직 모르면(undefined) 위탁(0kg이면 기내)을 보인다.
 */
export function useNewItemForm(category: ItemFormValue['category'], mine?: Ref<MyItems | null>) {
  const selected = ref<ItemFormValue['location']>(null)
  const suggested = ref<ItemFormValue['location'] | undefined>()
  const location = computed<ItemFormValue['location']>({
    get: () => {
      if (selected.value) return selected.value
      return suggested.value === undefined ? defaultLocation(mine?.value?.baggage) : suggested.value
    },
    set: (next) => {
      selected.value = next
    },
  })
  const form = ref({ ...emptyItemForm(), category, location })
  return { form, selected, suggested }
}

/**
 * 짐을 추가한다. 답을 받지 못해 같은 내용을 다시 보내면 같은 `Idempotency-Key`를 써서 짐이 하나만 생긴다(S25, #443).
 * 내용을 바꾸면 새 키를 쓴다. 그 키로 만든 짐이 이미 지워졌거나 키가 어긋났으면 다음에는 새 키로 보낸다.
 */
export function useCreateItem(tripId: Ref<string>) {
  let sent: { content: string; key: string } | null = null

  return async function createItem(body: CreateItemRequest) {
    const content = JSON.stringify([tripId.value, body])
    if (sent?.content !== content) sent = { content, key: newIdempotencyKey() }
    try {
      return await call(
        api.POST('/trips/{tripId}/items', {
          params: { path: { tripId: tripId.value }, header: { 'Idempotency-Key': sent.key } },
          body,
        }),
      )
    } catch (error) {
      if (
        error instanceof ApiError &&
        (error.code === 'ITEM_NOT_FOUND' || error.code === 'IDEMPOTENCY_KEY_REUSED')
      )
        sent = null
      throw error
    }
  }
}

/**
 * 짐 추가의 응답 전에 떠난 뒤의 실패를 알린다(#784).
 * 떠난 화면은 옮기지 않고 어느 짐인지 이름을 넣어 토스트만 띄운다. 로그인이 끊긴 401은 로그인으로 보낸다.
 */
export function useLeftItemCreate() {
  const toast = useToastStore()
  const handleError = useTripErrorHandler()

  /** `name`은 요청을 보낼 때의 이름이다. */
  return function notifyFailure(error: unknown, name: string) {
    if (!(error instanceof ApiError) || error.code === 'UNAUTHENTICATED') return handleError(error)
    // 이미 추가됐을 수 있으면 실패라고 하지 않는다. 다시 추가하면 둘이 된다.
    toast.show(
      isAnswerLost(error)
        ? `'${name}' 추가 결과를 확인하지 못했어요. 짐 목록을 확인해 주세요.`
        : `${withQuotedObject(name)} 추가하지 못했어요. 다시 추가해 주세요.`,
    )
  }
}
