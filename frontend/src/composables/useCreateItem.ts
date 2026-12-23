import type { Ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { newIdempotencyKey } from '@/utils/expense'

type CreateItemRequest = components['schemas']['CreateItemRequest']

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
