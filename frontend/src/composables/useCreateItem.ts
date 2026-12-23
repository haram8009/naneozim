import { computed, ref, type Ref } from 'vue'
import { defaultLocation, emptyItemForm, type ItemFormValue } from '@/utils/itemForm'
import type { MyItems } from './useMyItems'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { newIdempotencyKey } from '@/utils/expense'

type CreateItemRequest = components['schemas']['CreateItemRequest']

/** 직접 고른 위치만 전송한다. 허용량이 늦게 도착해도 선택은 보존하고, 미선택 시 위험 품목·허용량 처리는 서버에 맡긴다. */
export function useNewItemForm(category: ItemFormValue['category'], mine?: Ref<MyItems | null>) {
  const selected = ref<ItemFormValue['location']>(null)
  const location = computed<ItemFormValue['location']>({
    get: () => selected.value ?? defaultLocation(mine?.value?.baggage),
    set: (next) => {
      selected.value = next
    },
  })
  const form = ref({ ...emptyItemForm(), category, location })
  return { form, selected }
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
