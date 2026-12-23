import { defaultLocation } from '@/utils/itemForm'
import { newIdempotencyKey } from '@/utils/expense'
import { rememberRoom, trackBeta } from '@/utils/betaEvents'
import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useToastStore } from '@/stores/useToastStore'
import { useRecommendations } from './useRecommendations'
import { useTripErrorHandler } from './useTripErrorHandler'

type S = components['schemas']
export type Picker = {
  tripId: string
  candidates: (S['InitialCandidate'] & { conditions?: S['ItemConditions'] | null })[]
  locked?: boolean
  notices?: string[]
  warnings?: { itemId: number | null; text: string }[]
  refresh?: () => void
}
type SuggestedItem = components['schemas']['SuggestedItem']

/**
 * 처음 개인 짐 고르기(AI·T, log 12/21). `check`로 아직 고르지 않았는지 묻고, 그렇다면 시트를 연다(`open`).
 * 닫으면 아무것도 보내지 않는다. 고르면 그 짐만 개인 짐이 된다(api.md 처음 짐 고르기).
 * 목적지는 시트의 칸 이름에 쓴다. 홈은 자기 응답의 목적지를 넘기고, 넘기지 않으면 고를 짐이 있을 때만 방을 불러 알아낸다.
 */
export function useInitialItems(tripId: Ref<string>, destination?: () => string | undefined) {
  const picker = ref<Picker>()
  let batchKey = ''
  const items = ref<SuggestedItem[]>([])
  const tripDestination = ref<string>()
  const open = ref(false)
  const sending = ref(false)
  const toast = useToastStore()
  const recommendations = useRecommendations(tripId, open)
  const handleError = useTripErrorHandler()

  // 화면을 떠나거나 다시 물으면 앞 응답은 버린다.
  let latest = 0
  onScopeDispose(() => {
    latest += 1
    room += 1
  })
  // 같은 화면에서 다른 방으로 옮기면 앞 방의 시트와 짐을 버린다. 새 방은 화면이 다시 묻는다.
  // 보내는 중이던 앞 방의 결과도 버리고(room), 새 방 시트의 버튼을 잠그지 않게 푼다.
  let room = 0
  watch(tripId, () => {
    latest += 1
    room += 1
    open.value = false
    picker.value = undefined
    items.value = []
    sending.value = false
  })

  /** 아직 고르지 않았으면 시트를 연다. 묻다가 실패하면 열지 않는다(화면은 자기 조회로 오류를 보인다). */
  async function check(afterCreate = false) {
    const request = ++latest
    const id = tripId.value
    const params = { path: { tripId: id } }
    // 다시 물었거나 다른 방으로 옮겼으면 앞 응답은 버린다.
    const stale = () => request !== latest || id !== tripId.value
    try {
      const found = await call(api.GET('/trips/{tripId}/me/initial-items', { params }))
      if (!found.pending) {
        if (!stale()) open.value = false
        return
      }
      // 저장한 위치가 없는 일반 짐에만 이번 여행의 기본 위치를 채운다. 위험 품목은 직접 고른다.
      const missing = found.candidates?.filter(
        (c) => c.source === 'FAVORITE' && c.location === null && !c.carriageCaution,
      )
      if (missing?.length) {
        const { baggage } = await call(api.GET('/trips/{tripId}/me/items', { params }))
        if (stale()) return
        for (const row of missing) row.location = defaultLocation(baggage)
      }
      let known = destination?.()
      if (known === undefined) {
        const { trip } = await call(api.GET('/trips/{tripId}', { params }))
        rememberRoom(id, trip.betaCohort)
        known = trip.destination
      }
      if (stale()) return
      batchKey = ''
      picker.value = found.candidates ? { tripId: id, candidates: found.candidates } : undefined
      items.value = found.candidates
        ? found.items.filter((i) =>
            found.candidates?.some(
              (c) => c.source !== 'FAVORITE' && c.catalogItemId === i.catalogItemId,
            ),
          )
        : found.items
      if (items.value.some((i) => i.recommended))
        trackBeta({ name: 'suggestion_shown', tripId: id })
      tripDestination.value = known
      open.value = true
    } catch (error) {
      if (!(error instanceof ApiError)) throw error
      if (stale()) return
      // 그 밖의 오류(방을 찾을 수 없음 등)는 화면이 자기 조회로 보인다. 시트만 열지 않는다.
      if (error.code === 'UNAUTHENTICATED') handleError(error)
    } finally {
      if (afterCreate && !stale()) recommendations.pending.value = true
    }
  }

  /** 보내는 동안은 닫지 않는다. */
  function close() {
    if (!sending.value) open.value = false
  }

  async function showResults(
    issues: S['FavoriteCopyResult'][],
    favorites: S['FavoriteCopyRow'][],
    moved: () => boolean,
  ) {
    const state = picker.value
    if (!state) return
    const { tripId: id, candidates } = state
    const retryIds = new Set<number>()
    const warnings = [...(state.warnings ?? [])]
    const notices: string[] = []
    for (const { clientRowId, result, code, findings, itemId } of issues) {
      const item = candidates.find((c) => String(c.favoriteId) === clientRowId)
      const name = (item?.name ?? '짐') + ' · '
      if (result === 'CREATED') {
        const message = findings?.includes('INVALID_LOCATION')
          ? '반입할 수 없는 위치예요. 위치를 바꿔 주세요.'
          : '반입 조건을 확인해 주세요.'
        warnings.push({ itemId, text: name + message })
      } else if (code === 'ITEM_NOT_FOUND') notices.push(name + '저장 목록에 없어요.')
      else if (code === 'CARRIAGE_PROHIBITED') notices.push(name + '반입할 수 없어요.')
      else {
        retryIds.add(Number(clientRowId))
        notices.push(
          name +
            (result === 'SKIPPED'
              ? '이미 선택을 마쳤어요. 등록 상태를 확인해 주세요.'
              : '다시 추가해 주세요.'),
        )
      }
    }
    if (!warnings.length && !notices.length) {
      open.value = false
      return
    }
    const result = { tripId: id, notices, warnings }
    picker.value = { ...result, candidates: [] }
    if (!retryIds.size) return
    async function refresh() {
      sending.value = true
      try {
        const fresh = await call(
          api.GET('/trips/{tripId}/me/initial-items', { params: { path: { tripId: id } } }),
        )
        if (moved()) return
        const candidates = (fresh.candidates ?? []).flatMap((c) => {
          if (!c.favoriteId || !retryIds.has(c.favoriteId)) return []
          const draft = favorites.find((f) => f.favoriteId === c.favoriteId)
          return [{ ...c, ...draft, selected: false }]
        })
        batchKey = newIdempotencyKey()
        picker.value = { ...result, candidates }
      } catch (error) {
        if (!moved()) handleError(error)
      } finally {
        if (!moved()) sending.value = false
      }
    }
    picker.value.refresh = refresh
    await refresh()
  }

  /** 고른 짐을 보낸다. 고를 수 없는 짐이 섞였으면(400) 문구를 띄우고 고를 짐을 다시 부른다. */
  async function choose(
    catalogItemIds: number[],
    manuallySelectedCatalogItemIds: number[] = [],
    favorites: S['FavoriteCopyRow'][] = [],
  ): Promise<boolean> {
    if (sending.value) return false
    sending.value = true
    const sentIn = room
    const moved = () => sentIn !== room
    try {
      const path = { tripId: tripId.value }
      const response = picker.value?.notices
        ? await call(
            api.POST('/trips/{tripId}/items/batch', {
              params: { path, header: { 'Idempotency-Key': batchKey } },
              body: { rows: favorites },
            }),
          )
        : await call(
            api.POST('/trips/{tripId}/me/initial-items', {
              params: { path: { tripId: tripId.value } },
              body: {
                catalogItemIds,
                ...(favorites.length && { favorites }),
                ...(manuallySelectedCatalogItemIds.length && { manuallySelectedCatalogItemIds }),
              },
            }),
          )
      if (moved()) return false
      if (
        items.value.some((item) => item.recommended && catalogItemIds.includes(item.catalogItemId))
      )
        trackBeta({ name: 'suggestion_saved', tripId: path.tripId })
      if (
        manuallySelectedCatalogItemIds.length ||
        items.value.some((i) => i.recommended && catalogItemIds.includes(i.catalogItemId))
      )
        recommendations.pending.value = true
      const issues = response?.rows.filter((r) => r.result !== 'CREATED' || r.findings?.length)
      if (picker.value) await showResults(issues ?? [], favorites, moved)
      else open.value = false
      return true
    } catch (error) {
      // 보내는 사이 다른 방으로 옮겼으면 앞 방의 결과는 버린다.
      if (moved()) return false
      if (picker.value && error instanceof ApiError) {
        if (error.code === 'IDEMPOTENCY_KEY_REUSED') {
          const skipped = favorites.map(({ clientRowId }) => ({
            clientRowId,
            result: 'SKIPPED' as const,
            itemId: null,
            code: null,
            findings: null,
          }))
          await showResults(skipped, favorites, moved)
          return false
        }
        picker.value.locked = error.code === 'INTERNAL_ERROR'
      }
      if (!picker.value?.notices && error instanceof ApiError && error.code === 'INVALID_INPUT') {
        toast.show(error.message)
        // 다시 물은 뒤에 닫혔는지 알 수 있게 기다린다(그사이 다른 기기에서 골랐으면 닫힌다).
        await check()
      } else handleError(error)
      return false
    } finally {
      if (!moved()) sending.value = false
    }
  }

  return {
    recommendations,
    picker,
    items,
    destination: tripDestination,
    open,
    sending,
    check,
    close,
    choose,
  }
}
