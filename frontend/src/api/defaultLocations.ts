import { api, call } from './client'
import type { components } from './schema'

type S = components['schemas']

/** item-validations가 한 번에 받는 줄 수 */
const MAX_ROWS = 20

/**
 * 위치를 정하지 않은 짐을 내 짐으로 저장하면 들어가는 위치를 보낸 순서대로 받는다(NT68, #801).
 * 품목과 허용량을 보고 서버가 정한다. 위험 품목이면 null이다.
 */
export async function fetchDefaultLocations(
  tripId: string,
  items: { name: string; catalogItemId?: number | null }[],
  signal?: AbortSignal,
): Promise<(S['ItemLocation'] | null)[]> {
  const rows = items.map(({ name, catalogItemId }, index) => ({
    clientRowId: String(index),
    name,
    quantity: 1,
    ...(catalogItemId != null && { catalogItemId }),
  }))
  const chunks = Array.from({ length: Math.ceil(rows.length / MAX_ROWS) }, (_, i) =>
    rows.slice(i * MAX_ROWS, (i + 1) * MAX_ROWS),
  )
  const answers = await Promise.all(
    chunks.map((chunk) =>
      call(
        api.POST('/trips/{tripId}/item-validations', {
          params: { path: { tripId } },
          body: { rows: chunk },
          signal,
        }),
      ),
    ),
  )
  return answers.flatMap((answer) => answer.rows.map((row) => row.defaultLocation ?? null))
}
