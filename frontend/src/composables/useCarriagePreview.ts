import { trackBeta } from '@/utils/betaEvents'
import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { carriageNotice, LOCATIONS, verdictText } from '@/utils/carriage'
import { blocked } from '@/utils/carriageFix'
import { gramsFromInput, gInput } from '@/utils/format'
import type { ItemFormValue } from '@/utils/itemForm'
import { useItemConditions } from './useItemConditions'
import { useTripErrorHandler } from './useTripErrorHandler'

export type CarriagePreview = components['schemas']['CarriagePreviewResponse']
type CatalogCandidate = components['schemas']['CatalogCandidate']

/** 입력을 멈춘 뒤 부르기까지 기다리는 시간. 글자마다 부르지 않는다. */
export const PREVIEW_DELAY_MS = 300

/** 이름 확인으로 고른 품목이 금지인 위치 아래 한 줄(Figma 1314:8051 '위탁에는 넣을 수 없어요'). */
const BLOCKED_TEXT = {
  CABIN: '기내에는 넣을 수 없어요',
  CHECKED: '위탁에는 넣을 수 없어요',
  ON_BODY: '몸에 지닐 수 없어요',
} as const

/**
 * 짐 추가·수정에서 저장 전에 이름으로 예상 무게와 세 위치의 반입 판정을 받는다(log 12/09 '저장 전 반입 판정').
 * 이름(앞뒤 공백을 뺀 1~20자)이 맞을 때만 부르고, 요청 내용이 바뀐 뒤 온 앞 응답은 버린다.
 * 이름이 바뀌면 새 판정이 오기 전에 앞 판정을 지운다. 실패하면 판정 없이 둔다.
 * 입력 중에 저절로 부르는 요청이라 로그인 끊김·멤버가 아닌 여행방만 여행방 화면 규칙대로 처리하고,
 * 400·서버 오류는 토스트 없이 넘긴다. 저장할 때 같은 오류를 알린다.
 */
export function useCarriagePreview(
  tripId: Ref<string>,
  query: () => { name: string; quantity: number; excludeItemId?: number },
) {
  const preview = ref<CarriagePreview | null>(null)
  /** `preview`가 지금 입력(이름·수량)으로 받은 것인지. 다시 받는 동안에는 false다. */
  const fresh = ref(false)
  /** 지금 입력의 답을 기다리는 중인지. 실패해도 끝난 것이다. 로그인이나 내 여행으로 옮길 때만 켜 둔다. */
  const pending = ref(false)
  const handleError = useTripErrorHandler()
  let latest = 0
  let timer: ReturnType<typeof setTimeout> | undefined
  onScopeDispose(() => {
    clearTimeout(timer)
    latest += 1
  })

  async function load() {
    const { name, quantity, excludeItemId } = query()
    const trimmed = name.trim()
    const request = ++latest
    if (trimmed.length < 1 || trimmed.length > 20) {
      preview.value = null
      pending.value = false
      return
    }
    try {
      const response = await call(
        api.GET('/trips/{tripId}/me/carriage-preview', {
          params: {
            path: { tripId: tripId.value },
            query: {
              name: trimmed,
              quantity,
              ...(excludeItemId !== undefined && { excludeItemId }),
            },
          },
        }),
      )
      if (request !== latest) return
      preview.value = response
      fresh.value = true
    } catch (error) {
      if (request !== latest) return
      preview.value = null
      if (
        !(error instanceof ApiError) ||
        error.code === 'UNAUTHENTICATED' ||
        error.code === 'TRIP_NOT_FOUND'
      ) {
        // 다른 화면으로 옮기는 중이다. 끝난 것으로 알리면 기다리던 저장이 이어서 나간다(#806).
        handleError(error)
        return
      }
    }
    pending.value = false
  }

  watch(
    () => query().name.trim(),
    () => {
      preview.value = null
    },
  )
  watch(
    () => JSON.stringify({ tripId: tripId.value, ...query() }),
    () => {
      // 요청 내용이 바뀌면 이미 보낸 요청은 무효다. 타이머를 기다리는 동안 도착한 앞 응답도 버린다.
      latest += 1
      fresh.value = false
      pending.value = true
      clearTimeout(timer)
      timer = setTimeout(load, PREVIEW_DELAY_MS)
    },
    { immediate: true },
  )
  return { preview, fresh, pending }
}

/**
 * 내 짐 추가·수정 폼에 미리보기를 잇는다. 무게 칸이 비었거나 예상 무게 그대로면 새 예상 무게로 채우고
 * '예상'을 붙인다. 직접 넣은 무게는 덮지 않는다(log 12/10 '짐 이름 바꾸기'와 같은 규칙).
 * 예상 무게는 사전 품목 → 자동 분석(`aiWeightG`) → 짐 수정에서 저장돼 있던 예상 무게 순서로 고른다(정책 3-A 5).
 * 이름이 바뀌면 예상 무게만 바로 비우고 직접 넣은 무게는 남긴다. 칸을 채우는 곳(`fill`)과 저장 요청의
 * 무게(`weightBody`)는 여기뿐이다. 짐 수정은 폼을 채우기 전에 `loadWeight`로 저장된 무게를 알린다.
 * 짐 수정에서 직접 넣은 무게가 있던 짐(`fillEmpty`가 false)은 빈 칸을 채우지 않는다. 비우고 저장하면
 * 서버가 그 무게를 그대로 두므로(log 12/10 '짐 수정의 빈 무게 칸') 예상 무게를 보이면 저장 결과와 달라진다.
 *
 * 이름 확인(N03, log 12/22): 사전에 없는 이름이고 항공편이 있으면 `nameCheck`가 'unmatched'다.
 * 후보를 고르면(`choose`) 이름을 바꾸지 않는 한 고른 품목 이름으로 미리 보고 'chosen'이 된다.
 * 고른 품목은 `catalogItemId`로 저장 요청에 보낸다. 이름을 그 품목의 표준명으로 바꿔도 남고, 다른 이름으로 고치면 잊는다(log 12/22 N05).
 */
export function useItemFormCarriage(
  tripId: Ref<string>,
  form: Ref<ItemFormValue>,
  options: {
    excludeItemId?: () => number | undefined
    fillEmpty?: () => boolean
    /** 자동 분석(S24)이 준 1개 무게. 아직 없거나 모르면 null. */
    aiWeightG?: () => number | null
    analysis?: () => (components['schemas']['ItemAnalysis'] & { quantity: number }) | null
  } = {},
) {
  const { excludeItemId, fillEmpty = () => true, aiWeightG = () => null } = options
  /** 지금 칸에 채운 예상 무게(g)와 그 출처. 직접 넣은 무게면 칸의 값과 다르다. */
  const estimatedG = ref<number | null>(null)
  const source = ref<'CATALOG' | 'AI' | 'SAVED'>('CATALOG')
  let savedWeight: { name: string; weightG: number | null } | null = null
  const chosen = ref<(CatalogCandidate & { unitWeightG?: number }) | null>(null)
  /** 이름 확인에서 고른 품목. 이름을 표준명으로 바꿔도 남아 저장 요청에 보낸다(log 12/22 N05). */
  const picked = ref<CatalogCandidate | null>(null)
  /** 서버에 품목을 골라 저장돼 있는 이름. `forgotten`은 이 화면에서 다시 골라 그 품목을 잊었는지. */
  const savedPick = ref<{ name: string; forgotten: boolean } | null>(null)
  const {
    preview: rawPreview,
    fresh: rawFresh,
    pending: previewing,
  } = useCarriagePreview(tripId, () => ({
    name: chosen.value?.name ?? form.value.name,
    quantity: form.value.quantity,
    excludeItemId: excludeItemId?.(),
  }))
  // 직접 선택하거나 거절한 품목을 자동으로 다시 적용하지 않는다.
  const dismissed = ref(false)
  const suggestion = computed(() => {
    if (dismissed.value || chosen.value || picked.value) return null
    const row = options.analysis?.()
    return row?.availability && !row.catalogItem ? row : null
  })
  const caution = computed(() => suggestion.value?.cautionItem ?? null)
  const preview = computed<CarriagePreview | null>(() => {
    const row = suggestion.value
    if (!row?.cautionItem) return rawPreview.value
    return {
      catalogMatched: false,
      restricted: true,
      estimatedWeightG: row.cautionItem.unitWeightG,
      carriage: row.quantity === form.value.quantity ? row.availability : null,
    }
  })
  /**
   * 저장 요청에 보낼 품목 ID. 직접 고른 품목, 자동으로 적용한 주의 품목 순서다.
   * 둘 다 없거나 고른 뒤 이름을 다른 이름으로 고쳤으면 undefined.
   * 저장된 품목을 잊고 이름은 그대로면 null이다. 보내지 않으면 서버가 옛 품목을 둔다(#712).
   */
  const catalogItemId = computed(() => {
    const applied = picked.value ?? caution.value
    if (applied) return applied.catalogItemId
    const { name, forgotten } = savedPick.value ?? {}
    return forgotten && name === form.value.name.trim() ? null : undefined
  })
  const fresh = computed(() => !!caution.value || rawFresh.value)
  /** 추가 조건(S25). 반입 판정은 미리보기 대신 이것의 `carriage`를 쓴다. */
  const conditions = useItemConditions(tripId, preview, fresh, () => ({
    name: form.value.name,
    catalogItemId: chosen.value?.catalogItemId ?? catalogItemId.value,
    caution: !!caution.value,
    quantity: form.value.quantity,
    excludeItemId: excludeItemId?.(),
  }))
  const estimated = computed(
    () => estimatedG.value !== null && gramsFromInput(form.value.weightText) === estimatedG.value,
  )
  /** 고른 품목을 바꾸거나 잊은 뒤 미리보기를 다시 받기 전. 지금 미리보기는 앞서 고른 품목의 것이다. */
  let previewStale = false
  /** 알고 있는 예상 무게 가운데 가장 앞서는 것. 아무것도 받지 못했으면 undefined. */
  function bestEstimate() {
    const catalogG = (!previewStale && preview.value?.estimatedWeightG) || null
    if (catalogG !== null) return { weightG: catalogG, from: 'CATALOG' } as const
    // 고른 품목으로 미리보기를 다시 받는 동안에는 후보와 함께 온 그 품목의 무게를 쓴다. 앞 이름의 AI 무게는 쓰지 않는다.
    if (chosen.value?.unitWeightG !== undefined)
      return { weightG: chosen.value.unitWeightG, from: 'CATALOG' } as const
    const aiG = aiWeightG()
    if (aiG !== null) return { weightG: aiG, from: 'AI' } as const
    if (savedWeight && savedWeight.name === form.value.name.trim())
      return { weightG: savedWeight.weightG, from: 'SAVED' } as const
    // 저장된 품목을 잊었으면 미리보기를 받지 못했어도 그 품목의 예상 무게를 비운다(#712).
    return preview.value || savedPick.value?.forgotten
      ? ({ weightG: null, from: 'CATALOG' } as const)
      : undefined
  }
  function fill() {
    const empty = form.value.weightText.trim() === ''
    if (empty ? !fillEmpty() : !estimated.value) return
    const next = bestEstimate()
    if (!next) return
    estimatedG.value = next.weightG
    source.value = next.from
    form.value.weightText = gInput(next.weightG)
  }
  /** 짐 수정이 불러온 짐의 무게. 예상 무게면 그 이름인 동안 예상으로 다룬다. */
  function loadWeight(item: { name: string; weightG: number | null; weightEstimated: boolean }) {
    savedWeight = item.weightEstimated ? { name: item.name, weightG: item.weightG } : null
    estimatedG.value = item.weightEstimated ? item.weightG : null
    source.value = 'SAVED'
  }
  watch(aiWeightG, (weightG) => {
    if (weightG !== null) fill()
  })
  /**
   * 저장 요청에 넣을 무게. 빈 칸, 사전 무게, 저장돼 있던 예상 무게는 보내지 않아 서버가 채우거나 그대로 둔다.
   * 서버가 모르는 AI 무게만 예상 무게라는 표시(`weightEstimated`)와 함께 보낸다(#535).
   */
  const weightBody = computed<{ weightG?: number; weightEstimated?: true }>(() => {
    const weightG = gramsFromInput(form.value.weightText)
    if (weightG === null) return {}
    if (!estimated.value) return { weightG }
    return source.value === 'AI' ? { weightG, weightEstimated: true } : {}
  })
  /**
   * 짐 수정에서 저장된 짐의 이름과 품목. 이름 칸이 저장된 이름이고, 그 이름만으로는 품목을 찾지 못하고, 항공편이 있으면
   * (이름 확인이 '확인 필요'를 띄울 자리) 이 품목을 고른 상태로 두고 표준명으로 다시 미리 본다(log 12/22 N05).
   * 이름을 고치면 고른 상태가 풀리고, 저장된 이름으로 되돌리면 다시 고른 상태가 된다. 저장 결과도 그 품목이라서다.
   * 이름 확인에서 다시 고르면 잊는다.
   */
  let saved: { name: string; candidate: CatalogCandidate } | null = null
  function reopen(next: CarriagePreview) {
    if (!saved || chosen.value || next.catalogMatched || !next.carriage) return false
    if (saved.name !== form.value.name.trim()) return false
    chosen.value = saved.candidate
    return true
  }
  watch(preview, (next) => {
    previewStale = false
    if (next && reopen(next)) return
    // 고른 품목도 별칭으로 찾은 이름처럼 예상 무게를 채운다. 저장하면 서버가 그 품목의 무게로 둔다(log 12/22 N05).
    if (next) fill()
  })
  // 이름이 바뀌면 고른 품목을 잊는다. 고른 품목과 같은 이름이면 미리보기를 다시 받지 않으므로 지금 판정으로 무게를 채운다.
  watch(
    () => form.value.name.trim(),
    (name) => {
      // 앞 이름으로 채운 예상 무게를 지운다. 저장된 이름이면(처음 불러온 때나 되돌린 때) 저장된 예상 무게를 둔다.
      if (estimated.value) {
        if (savedWeight?.name === name) fill()
        else {
          estimatedG.value = null
          form.value.weightText = ''
        }
      }
      dismissed.value = false
      const before = chosen.value
      chosen.value = null
      if (picked.value?.name !== name) picked.value = null
      if (before?.name === name && preview.value) fill()
    },
  )
  /**
   * 이름을 바꾸는 데 동의했으면 표준명으로 바꾸고, 아니면 원문을 두고 고른 품목으로 미리 본다.
   * null('잘 모르겠어요')이면 고른 품목을 잊는다. 저장된 품목의 예상 무게도 함께 잊는다(#712).
   */
  function choose(
    candidate: (CatalogCandidate & { unitWeightG?: number }) | null,
    rename: boolean,
  ) {
    dismissed.value = true
    if (candidate) trackBeta({ name: 'match_chosen', tripId: tripId.value })
    saved = null
    if (savedPick.value) {
      savedPick.value.forgotten = true
      savedWeight = null
    }
    picked.value = candidate
    if (candidate && rename) form.value.name = candidate.name
    else {
      const before = chosen.value
      chosen.value = candidate
      if (candidate?.catalogItemId === before?.catalogItemId) return
      conditions.forget()
      previewStale = true
      fill()
    }
  }
  /**
   * 짐 수정이 불러온 짐의 이름과 품목을 넘긴다. 폼을 채운 뒤 부른다. 표준명이 이름과 같으면 고른 상태로 열 일이 없다.
   * 충돌로 다시 채워 미리보기 조건이 그대로면 미리보기를 다시 받지 않으므로 지금 판정으로 바로 연다.
   */
  function restore(name: string, candidate: CatalogCandidate | null) {
    saved = candidate && candidate.name !== name ? { name, candidate } : null
    savedPick.value = saved && { name, forgotten: false }
    if (preview.value) reopen(preview.value)
  }
  function dismissCaution() {
    dismissed.value = true
    conditions.forget()
    fill()
  }
  // 사전에 없다고 판정받은 이름. 고른 품목을 잊어 미리보기를 다시 받는 동안에도 이름 확인을 그대로 둔다.
  const unmatchedName = ref<string | null>(null)
  const looked = ref<{ name: string; matched: boolean } | null>(null)
  watch(preview, (next) => {
    if (!next || chosen.value) return
    const name = form.value.name.trim()
    looked.value = { name, matched: next.catalogMatched }
    unmatchedName.value = !next.catalogMatched && next.carriage ? name : null
  })
  /** 지금 이름이 사전에 있는지. 고른 품목이 있으면 true, 아직 모르면 null. 항공편이 없어도 안다. */
  const matched = computed(() => {
    if (chosen.value) return true
    return looked.value?.name === form.value.name.trim() ? looked.value.matched : null
  })
  const nameCheck = computed<'unmatched' | 'chosen' | null>(() => {
    if (chosen.value) return 'chosen'
    return unmatchedName.value === form.value.name.trim() ? 'unmatched' : null
  })
  const checkedName = computed(
    () => chosen.value?.name ?? caution.value?.name ?? form.value.name.trim(),
  )
  /** 지금 판정에서 넣을 수 없는 위치. 수량만 넘친 위치는 줄이면 되므로 뺀다(저장할 때 여는 시트와 같은 기준). */
  const blockedLocations = computed(() => {
    const carriage = conditions.carriage.value
    return carriage ? LOCATIONS.filter((location) => blocked(carriage[location])) : []
  })
  const nowhere = computed(() => blockedLocations.value.length === LOCATIONS.length)
  /** 판정한 품목 이름과 고른 위치의 판정. 반입 규정 상세가 쓴다. 위치를 고르지 않았거나 항공편 없음이면 null. */
  const checked = computed(() => {
    const carriage = conditions.carriage.value
    if (!carriage) return null
    // 어디에도 넣을 수 없으면 위치를 고르기 전에도 알린다. 위탁은 용량이 아니라 위치만 사유로 주므로
    // 용량이 문제인 위치를 먼저 본다(useCarriageBlock과 같다).
    const fixable = LOCATIONS.find((value) =>
      carriage[value].reasons.some(({ code }) => code === 'CONDITION_NOT_MET'),
    )
    const location = form.value.location ?? (nowhere.value ? (fixable ?? 'CHECKED') : null)
    if (!location) return null
    return { name: checkedName.value, location, verdict: carriage[location] }
  })
  /** 지금 입력으로 받은 세 위치의 판정. 저장할 때 여는 시트가 쓴다. 다시 받는 중이거나 항공편 없음이면 null. */
  const judged = computed(() => {
    const carriage = conditions.carriage.value
    return conditions.fresh.value && carriage ? { name: checkedName.value, carriage } : null
  })
  /** 이 짐을 뺀 내 짐의 같은 품목 수와 한도. 수량을 바꿔 다시 확인하는 동안에도 남겨 안내가 깜빡이지 않는다. */
  const quota = ref<{ mine: number; max: number } | null>(null)
  watch([judged, conditions.carriage], ([now, carriage]) => {
    if (!carriage) quota.value = null
    if (!now) return
    const over = now.carriage.CABIN.reasons.find(({ code }) => code === 'QUANTITY_EXCEEDED')
    const { totalQuantity: total = null, maxQuantity: max = null } = over ?? {}
    // 용량 합계가 넘은 것이면 개수가 없다. 개수 한도는 세 위치에 똑같이 걸린다.
    quota.value = total === null || max === null ? null : { mine: total - form.value.quantity, max }
  })
  /** 합친 수량이 한도를 넘었을 때 수량 칸 아래에 둘 줄(Figma 1471:58860). 안 넘었으면 undefined. */
  const quantityHint = computed(() => {
    if (!quota.value) return undefined
    const { mine, max } = quota.value
    const total = mine + form.value.quantity
    if (total <= max) return undefined
    return [
      `${mine > 0 ? `기존 ${mine}개 포함 ` : ''}총 ${total}개 · 허용 ${max}개`,
      mine >= max ? '이미 한도만큼 챙겼어요' : `수량을 ${total - max}개 줄여 주세요`,
    ]
  })
  /**
   * 저장 응답의 사유(`findings`)에 저장 전에 보지 못한 것이 있는지. 저장하는 사이 규칙이나 합산이 바뀐 것이다(EX-3-12).
   * 저장 전 판정이 없었으면 비교할 수 없어 알리지 않는다. 내 짐 줄이 알린다.
   */
  function hasNewFindings(findings: components['schemas']['CarriageReasonCode'][] | null) {
    const carriage = judged.value?.carriage
    if (!findings || !carriage) return false
    const { location } = form.value
    const known = (location ? [location] : LOCATIONS).flatMap((value) =>
      carriage[value].reasons.map(({ code }) => code),
    )
    return findings.some((code) => !known.includes(code))
  }
  /** 고른 위치의 반입 안내. 위치를 고르지 않았거나 항공편 없음이면 null. */
  const notice = computed(() => {
    const { location } = form.value
    const verdict = checked.value?.verdict ?? null
    // 위치를 고르기 전에 뜨는 금지는 한 위치만의 일이 아니라 규칙 문구로 알린다.
    // 고른 품목이 금지면 위치 아래 빨간 한 줄, 조건부 허용은 노란 상자 그대로(log 12/22).
    // 이름 확인이 보이면 같은 뜻의 회색 줄은 뺀다.
    if (location && (chosen.value || caution.value) && verdict?.result === 'FORBIDDEN') {
      // 위치 때문이 아닌 금지는 내 짐 줄과 같은 문구로 알린다(log 12/23 '내 짐 줄의 금지 문구').
      const code = verdict.reasons[0]?.code
      const other = code === 'PROHIBITED' || code === 'QUANTITY_EXCEEDED'
      const text = other ? verdictText(verdict, location) : BLOCKED_TEXT[location]
      return { kind: 'blocked', text } as const
    }
    const next = carriageNotice(verdict)
    return next?.kind === 'unknown' && nameCheck.value ? null : next
  })
  /**
   * 세 위치의 판정에 더 확인할 것이 없는지. 확인 필요와 조건부 허용은 남은 확인이 있어 빼고, 어디에도 넣을 수 없는
   * 품목도 뺀다. 미확인과 금지를 반입 허용으로 보이지 않게 한다(정책 3-B). 항공편이 없으면 검사하지 않아 false다.
   */
  const verified = computed(() => {
    const carriage = conditions.carriage.value
    if (!carriage) return false
    const results = [carriage.CABIN, carriage.CHECKED, carriage.ON_BODY].map(({ result }) => result)
    return (
      results.every((result) => result !== 'NEEDS_REVIEW' && result !== 'LIMITED') &&
      results.some((result) => result !== 'FORBIDDEN')
    )
  })
  /**
   * 위치를 고르지 않고 저장하면 들어가는 위치와 항공편이 있는지. 수량과 관계없으므로, 수량을 바꾼 뒤 미리보기를
   * 받지 못해도 같은 이름과 품목이면 앞서 받은 것을 쓴다(#803).
   */
  const itemKey = computed(() =>
    JSON.stringify([
      form.value.name.trim(),
      chosen.value?.catalogItemId,
      caution.value?.catalogItemId,
    ]),
  )
  const placement = ref<{
    key: string
    location: CarriagePreview['defaultLocation']
    flight: boolean
  } | null>(null)
  watch(
    [preview, itemKey],
    ([next, key]) => {
      if (next) {
        placement.value = {
          key,
          location: next.restricted ? null : next.defaultLocation,
          // 주의 품목은 항공편이 있을 때만 오고, 그 판정은 수량을 바꾸면 비므로 항공편을 가리는 데 쓰지 않는다.
          flight: !!caution.value || next.carriage !== null,
        }
      } else if (placement.value?.key !== key) placement.value = null
    },
    { immediate: true },
  )
  /** 위치를 고르지 않고 저장하면 들어가는 위치. 위험 품목이면 비워 두므로 null이고, 아직 모르면 undefined다. */
  const suggestedLocation = computed(() => placement.value?.location)
  /** 위험 품목이라 위치를 골라야 하는지(S10). 항공편이 없으면 고르라고 하지 않는다. */
  const locationNeeded = computed(
    () =>
      form.value.location === null && placement.value?.location === null && placement.value.flight,
  )
  return {
    previewing,
    locationNeeded,
    suggestedLocation,
    caution,
    dismissCaution,
    quantityHint,
    hasNewFindings,
    conditions,
    blockedLocations,
    verified,
    matched,
    loadWeight,
    weightBody,
    estimated,
    notice,
    checked,
    judged,
    chosen,
    nameCheck,
    choose,
    restore,
    catalogItemId,
  }
}
