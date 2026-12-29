import { computed, onScopeDispose, ref, toRef, watch } from 'vue'
import { api, ApiError, call } from '@/api/client'
import { fetchDefaultLocations } from '@/api/defaultLocations'
import type { components } from '@/api/schema'
import { useRecommendations } from '@/composables/useRecommendations'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { defaultLocation } from '@/utils/itemForm'
import { trackPacking } from '@/utils/betaEvents'
import type { reviewRows } from './photo'

type Location = components['schemas']['ItemLocation']
type Request = components['schemas']['ScanConfirmRequest']
type Result = components['schemas']['ScanConfirmResponse']['rows'][number]
type Review = ReturnType<typeof reviewRows>
type Target = { name: string; input: Request['rows'][number]; outcome?: Result }

export const labels = {
  CHECKED: '체크 완료',
  ALREADY_CHECKED: '이미 체크',
  CREATED: '신규 등록',
  HELD: '보류',
  REJECTED: '등록 제한',
  FAILED: '실패',
} satisfies Record<Result['result'], string>

const reasons: Record<string, string> = {
  PROHIBITED: '반입이 금지된 짐이에요.',
  CONDITION_REQUIRED: '반입 조건을 확인해 주세요.',
  INVALID_LOCATION: '다른 보관 위치를 선택해 주세요.',
  CONDITION_NOT_MET: '반입 조건을 충족하지 않아요.',
  QUANTITY_EXCEEDED: '허용 수량을 초과했어요.',
  UNMATCHED: '일치하는 품목을 찾지 못했어요.',
  UNREVIEWED: '반입 규정을 아직 확인하지 못했어요.',
  OUT_OF_SCOPE: '반입 안내 대상이 아니에요.',
  REVIEW_OVERDUE: '최신 반입 규정을 확인해 주세요.',
  LOCATION_REQUIRED: '보관 위치를 정해 주세요.',
  DUPLICATE: '이미 등록된 짐이에요.',
  INVALID_INPUT: '이름과 수량을 확인해 주세요.',
}
export const finding = (code: string) => reasons[code] ?? '목록에서 자세한 내용을 확인해 주세요.'

function targets(review: Review, location: ReturnType<typeof defaultLocation>) {
  const list: Target[] = []
  const seen = new Set<number>()
  for (const { row, status, selected } of review) {
    if (status === '신규') {
      const name = row.name.trim()
      list.push({
        name,
        input: {
          clientRowId: crypto.randomUUID(),
          action: 'CREATE',
          name,
          quantity: row.quantity!,
          location,
          allowDuplicate: row.targets.includes('new'),
        },
      })
    } else if (status === '이미 체크' || status === '체크 예정') {
      for (const { name, id, version } of selected) {
        if (seen.has(id)) continue
        seen.add(id)
        list.push({
          name,
          input: { clientRowId: crypto.randomUUID(), action: 'CHECK', itemId: id, version },
        })
      }
    }
  }
  return list
}

export function useScan(
  trip: () => string,
  review: () => Review,
  signal: AbortSignal,
  applied: () => void,
  location: ReturnType<typeof defaultLocation> = defaultLocation(),
) {
  const plan = computed(() => targets(review(), location))
  const batch = ref<Target[]>([])
  const additions = computed(() => batch.value.filter((t) => t.input.action === 'CREATE'))
  const failed = computed(() => batch.value.filter((t) => t.outcome?.result === 'FAILED'))
  const counts = computed(() =>
    Object.entries(labels)
      .map(([key, label]) => ({
        label,
        count: batch.value.filter((t) => t.outcome?.result === key).length,
      }))
      .filter((c) => c.count),
  )
  const cleared = ref(false)
  const phase = ref<'review' | 'locations' | 'pending' | 'retry' | 'expired' | 'result'>('review')
  const handleError = useTripErrorHandler()
  const recommendations = useRecommendations(toRef(trip), ref(false))
  let analysisId = ''
  let tripId = ''
  let request: Request
  /**
   * 새로 체크한 짐 수를 사진마다 한 번 보낸다(#345). 실패한 짐을 다시 적용하면 수가 늘어,
   * 실패가 없을 때나 다른 사진을 적용할 때, 시트를 떠날 때 보낸다. 결과를 받지 못했으면 보내지 않는다.
   */
  function report() {
    if (!batch.value.some((t) => t.outcome)) return
    const checkedCount = batch.value.filter((t) => t.outcome?.result === 'CHECKED').length
    trackPacking({ name: 'photo_applied', tripId, checkedCount }, analysisId)
  }
  onScopeDispose(report)
  /** 새 짐의 위치를 서버에 묻는 중인지. 그동안 검토에 머무르고 적용을 잠근다. */
  const preparing = ref(false)
  /** 이름마다 서버가 정한 위치. 위험 품목처럼 정하지 않으면 null이다. */
  const suggested = new Map<string, Location | null>()
  /** 처음 위치를 채운 짐. 검토로 돌아갔다 와도 직접 고른 위치를 덮지 않는다. */
  const located = new WeakSet<Target>()
  const creates = () => plan.value.filter((t) => t.input.action === 'CREATE')
  // 사진을 다시 고르면 검토가 비워진다. 그때 묻던 위치는 버린다.
  let reviewed = 0
  watch(plan, (next) => next.length || reviewed++, { flush: 'sync' })
  /** 새 짐의 처음 위치를 채운다(#801). 묻는 동안 검토에서 고친 짐까지 채우고, 더 진행하면 안 되면 false. */
  async function locate() {
    const asked = reviewed
    for (;;) {
      const missing = creates().filter((t) => !suggested.has(t.name))
      if (!missing.length) break
      const locations = await fetchDefaultLocations(trip(), missing, signal)
      if (signal.aborted || asked !== reviewed) return false
      missing.forEach((t, index) => suggested.set(t.name, locations[index] ?? null))
    }
    for (const t of creates()) {
      if (located.has(t)) continue
      located.add(t)
      t.input.location = suggested.get(t.name) ?? location
    }
    return true
  }
  async function begin(id: string) {
    if (preparing.value || !plan.value.length || plan.value.length > 100) return
    if (creates().length) {
      preparing.value = true
      try {
        if (!(await locate())) return
      } catch (e) {
        if (!signal.aborted) handleError(e)
        return
      } finally {
        preparing.value = false
      }
      if (!plan.value.length || plan.value.length > 100) return
    }
    report()
    analysisId = id
    tripId = trip()
    batch.value = plan.value
    cleared.value = false
    if (additions.value.length) phase.value = 'locations'
    else void submit()
  }
  async function submit() {
    if (phase.value === 'pending' || recommendations.busy.value) return
    if (phase.value !== 'retry') {
      const rows = (phase.value === 'result' ? failed.value : batch.value).map((t) => t.input)
      request = { analysisId, requestId: crypto.randomUUID(), rows }
    }
    phase.value = 'pending'
    try {
      const result = await call(
        api.POST('/trips/{tripId}/items/scan-confirm', {
          params: { path: { tripId } },
          body: request,
          signal,
        }),
      )
      if (signal.aborted) return
      for (const row of result.rows) {
        const target = batch.value.find((t) => t.input.clientRowId === row.clientRowId)
        if (target) target.outcome = row
      }
      cleared.value ||= result.confirmationCleared
      applied()
      phase.value = 'result'
      if (!failed.value.length) report()
      if (result.rows.some((r) => r.result === 'CREATED')) void recommendations.decide([])
    } catch (e) {
      if (signal.aborted) return
      phase.value = e instanceof ApiError && e.code === 'INTERNAL_ERROR' ? 'retry' : 'expired'
      handleError(e)
    }
  }
  return {
    plan,
    batch,
    additions,
    failed,
    counts,
    cleared,
    phase,
    preparing,
    begin,
    submit,
    recommendations,
  }
}
