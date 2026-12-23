import { computed, ref, watch, onScopeDispose, type Ref } from 'vue'
import { betaConsent, trackBeta, distributionSession, recordApplication } from '@/utils/betaEvents'
import { api, call, ApiError } from '@/api/client'
import type { components } from '@/api/schema'
import type { TripHome } from './useTripHome'
import { useTripErrorHandler } from './useTripErrorHandler'

type Preview = components['schemas']['DistributionPreview']
type Status = 'membersChanged' | 'expired' | 'applying' | 'blocked' | 'warning' | 'confirmed'
function blockersFor({ members, sharedItems }: TripHome): Preview['blockers'] {
  const blockers: Preview['blockers'] = []
  const memberIds = members.filter((m) => !m.confirmed).map((m) => m.memberId)
  const itemIds = sharedItems.filter((i) => i.weightG === null).map((i) => i.id)
  if (memberIds.length) blockers.push({ code: 'NOT_ALL_CONFIRMED', memberIds })
  if (itemIds.length) blockers.push({ code: 'WEIGHT_MISSING', itemIds })
  if (!sharedItems.some((i) => i.assigneeMemberId === null))
    blockers.push({ code: 'NOTHING_TO_ASSIGN' })
  return blockers
}

export function useDistribution(home: Ref<TripHome | null>, reload: () => Promise<void>) {
  const handle = useTripErrorHandler()
  const title = ref('')
  const status = ref<Status>()
  const applying = computed(() => status.value === 'applying')
  const showProgress = ref(false)
  watch(applying, (busy, _, onCleanup) => {
    if (!busy) return
    const delay = window.setTimeout(() => (showProgress.value = true), 150)
    onCleanup(() => {
      window.clearTimeout(delay)
      showProgress.value = false
    })
  })
  const visibleStatus = computed(() =>
    applying.value && !showProgress.value ? undefined : status.value,
  )
  const preview = ref<Preview>()
  const retry = ref(false)
  const loading = '무게 한도에 맞춰 계산하고 있어요'
  const canRetry = computed(
    () => !reasons.value.length && preview.value?.status !== 'OPTIMAL' && title.value !== loading,
  )
  const member = (id: number) => home.value?.members.find((m) => m.memberId === id)?.name ?? '멤버'
  const item = (id: number) => home.value?.sharedItems.find((i) => i.id === id)?.name ?? '공용 짐'
  const reasons = ref<string[]>([])
  let key = ''
  let sequence = 0
  let timer: number | undefined
  function reset(message = '', state?: Status) {
    sequence++
    clearTimeout(timer)
    title.value = message
    status.value = state
    preview.value = undefined
    retry.value = false
    reasons.value = []
  }
  onScopeDispose(() => reset())
  const membersOf = (h: TripHome) => h.members.map((m) => m.memberId).join()
  const inputs = (h: TripHome) =>
    JSON.stringify([h.members.map((m) => [m.confirmed, m.bagRemainingPercent]), h.sharedItems])
  watch(
    () =>
      betaConsent.value && home.value && !blockersFor(home.value).length
        ? home.value.trip.id
        : undefined,
    (id) => {
      if (id) trackBeta({ name: 'distribution_ready', tripId: id }, id)
    },
    { immediate: true },
  )
  watch(home, (now, old) => {
    if (!old || !now || old.trip.id !== now.trip.id || old.me.memberId !== now.me.memberId)
      return reset()
    if (!title.value || status.value || retry.value) return
    if (membersOf(now) !== membersOf(old)) reset('', 'membersChanged')
    else if (inputs(now) !== inputs(old)) reset('짐이나 조건이 바뀌었어요')
  })
  async function calculate() {
    if (!home.value) return
    const { trip } = home.value
    reset('아직 나눌 수 없어요')
    const blockers = blockersFor(home.value)
    const current = distributionSession()
    const request = sequence
    try {
      if (!blockers.length) {
        title.value = loading
        const params = { path: { tripId: trip.id } }
        const result = await call(api.POST('/trips/{tripId}/distribution/preview', { params }))
        if (request !== sequence) return
        preview.value = result
        title.value = {
          OPTIMAL: '자동 분배 미리보기',
          FEASIBLE: '참고용 대안이에요',
          BLOCKED: '아직 나눌 수 없어요',
          INFEASIBLE: '나눌 수 있는 조합이 없어요',
          TIMEOUT: '계산 시간이 초과됐어요',
        }[result.status]
        blockers.push(...result.blockers)
        if (result.status === 'OPTIMAL' && result.expiresAt) {
          key = crypto.randomUUID()
          const remaining = Date.parse(result.expiresAt) - Date.now()
          if (
            current() &&
            remaining > 0 &&
            result.previewId &&
            result.assignments.length &&
            !blockers.length
          )
            trackBeta({ name: 'distribution_preview', tripId: trip.id }, result.previewId)
          timer = window.setTimeout(() => reset('', 'expired'), remaining)
        }
      }
      reasons.value = blockers.map((b) =>
        b.code === 'NOT_ALL_CONFIRMED'
          ? '목록 확정 필요 · ' + b.memberIds.map(member).join(', ')
          : b.code === 'WEIGHT_MISSING'
            ? '무게 입력 필요 · ' + b.itemIds.map(item).join(', ')
            : '담당자가 미정인 공용 짐이 없어요',
      )
    } catch (e) {
      if (request !== sequence) return
      reset('계산하지 못했어요')
      handle(e)
    }
  }
  async function apply() {
    const plan = preview.value
    if (!home.value || status.value || !plan?.previewId || !plan.expiresAt) return
    if (!retry.value && Date.parse(plan.expiresAt) <= Date.now()) return reset('', 'expired')
    clearTimeout(timer)
    const request = sequence
    const path = { tripId: home.value.trip.id }
    let applied = false
    status.value = 'applying'
    try {
      const params = { path, header: { 'Idempotency-Key': key } }
      const body = { previewId: plan.previewId }
      const current = distributionSession()
      const receipt = await call(api.POST('/trips/{tripId}/distribution/apply', { params, body }))
      if (current()) recordApplication(path.tripId, receipt.previewId, receipt.appliedItemIds)
      if (request !== sequence) return
      applied = true
      void reload()
      const me = await call(api.GET('/trips/{tripId}/me/items', { params: { path } }))
      if (request !== sequence) return
      if (me.confirmedAt) reset('', 'confirmed')
      else if (me.confirmBlockers.length) reset('', 'blocked')
      else if (me.confirmWarnings.length) reset('', 'warning')
      else reset('내 짐에서 목록을 다시 확정해 주세요')
    } catch (e) {
      if (request !== sequence) return
      if (applied) reset('적용했어요. 내 짐에서 확인해 주세요')
      else if (e instanceof ApiError && e.code === 'DISTRIBUTION_EXPIRED') reset('', 'expired')
      else if (e instanceof ApiError && e.code === 'INTERNAL_ERROR') {
        status.value = undefined
        retry.value = true
        title.value = '적용 결과를 확인하지 못했어요'
      } else {
        reset('다시 계산해 주세요')
        void reload()
      }
      handle(e)
    }
  }
  return {
    title,
    status: visibleStatus,
    applying,
    preview,
    reasons,
    member,
    item,
    canRetry,
    calculate,
    apply,
    retry,
    reset,
  }
}
