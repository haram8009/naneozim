import { trackBeta } from '@/utils/betaEvents'
import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { carriageNotice, verdictText } from '@/utils/carriage'
import { gramsFromInput, gInput } from '@/utils/format'
import type { ItemFormValue } from '@/utils/itemForm'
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
      )
        handleError(error)
    }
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
      clearTimeout(timer)
      timer = setTimeout(load, PREVIEW_DELAY_MS)
    },
    { immediate: true },
  )
  return { preview, fresh }
}

/**
 * 내 짐 추가·수정 폼에 미리보기를 잇는다. 무게 칸이 비었거나 예상 무게 그대로면 새 예상 무게로 채우고
 * '예상'을 붙인다. 직접 넣은 무게는 덮지 않는다(log 12/10 '짐 이름 바꾸기'와 같은 규칙).
 * 예상 무게는 보내지 않는다. 서버가 품목으로 다시 채워 '예상'으로 남긴다(api.md 짐 '입력 규칙').
 * `estimatedG`는 지금 칸에 채운 예상 무게(g). 짐 수정은 처음 채울 때 짐의 예상 무게를 넣는다.
 * 짐 수정에서 직접 넣은 무게가 있던 짐(`fillEmpty`가 false)은 빈 칸을 채우지 않는다. 비우고 저장하면
 * 서버가 그 무게를 그대로 두므로(log 12/10 '짐 수정의 빈 무게 칸') 예상 무게를 보이면 저장 결과와 달라진다.
 *
 * 이름 확인(N03, log 12/22): 사전에 없는 이름이고 항공편이 있으면 `nameCheck`가 'unmatched'다.
 * 후보를 고르면(`choose`) 이름을 바꾸지 않는 한 고른 품목 이름으로 미리 보고 'chosen'이 된다.
 * 고른 품목은 `catalogItemId`로 저장 요청에 보낸다. 이름을 그 품목의 표준명으로 바꿔도 남고, 다른 이름으로 고치면 잊는다(log 12/22 N05).
 * `catalogOff`는 서버가 이름 확인 찾기를 꺼 두었는지(OFF)다. 이름 확인 표시는 이름을 고치면 다시 그려지므로
 * 여행방 단위로 여기에 기억하고, 다른 방으로 가면 잊는다(openapi `CatalogSuggestionStatus` 'OFF … 버튼을 숨긴다').
 */
export function useItemFormCarriage(
  tripId: Ref<string>,
  form: Ref<ItemFormValue>,
  options: { excludeItemId?: () => number | undefined; fillEmpty?: () => boolean } = {},
) {
  const { excludeItemId, fillEmpty = () => true } = options
  const estimatedG = ref<number | null>(null)
  const chosen = ref<CatalogCandidate | null>(null)
  /** 이름 확인에서 고른 품목. 이름을 표준명으로 바꿔도 남아 저장 요청에 보낸다(log 12/22 N05). */
  const picked = ref<CatalogCandidate | null>(null)
  const catalogOff = ref(false)
  watch(tripId, () => (catalogOff.value = false))
  const { preview, fresh } = useCarriagePreview(tripId, () => ({
    name: chosen.value?.name ?? form.value.name,
    quantity: form.value.quantity,
    excludeItemId: excludeItemId?.(),
  }))
  const estimated = computed(
    () => estimatedG.value !== null && gramsFromInput(form.value.weightText) === estimatedG.value,
  )
  function fill(next: CarriagePreview) {
    const empty = form.value.weightText.trim() === ''
    if (empty ? !fillEmpty() : !estimated.value) return
    estimatedG.value = next.estimatedWeightG
    form.value.weightText = gInput(next.estimatedWeightG)
  }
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
    if (next && reopen(next)) return
    // 고른 품목도 별칭으로 찾은 이름처럼 예상 무게를 채운다. 저장하면 서버가 그 품목의 무게로 둔다(log 12/22 N05).
    if (next) fill(next)
  })
  // 이름을 지우면 그 이름으로 채운 예상 무게도 지운다. 직접 넣은 무게는 남긴다.
  watch(
    () => form.value.name.trim() === '',
    (empty) => {
      if (!empty || !estimated.value) return
      estimatedG.value = null
      form.value.weightText = ''
    },
  )
  // 이름이 바뀌면 고른 품목을 잊는다. 고른 품목과 같은 이름이면 미리보기를 다시 받지 않으므로 지금 판정으로 무게를 채운다.
  watch(
    () => form.value.name.trim(),
    (name) => {
      const before = chosen.value
      chosen.value = null
      if (picked.value?.name !== name) picked.value = null
      if (before?.name === name && preview.value) fill(preview.value)
    },
  )
  /**
   * 이름을 바꾸는 데 동의했으면 표준명으로 바꾸고, 아니면 원문을 두고 고른 품목으로 미리 본다.
   * null('잘 모르겠어요')이면 고른 품목을 잊는다.
   */
  function choose(candidate: CatalogCandidate | null, rename: boolean) {
    if (candidate) trackBeta({ name: 'match_chosen' })
    saved = null
    picked.value = candidate
    if (candidate && rename) form.value.name = candidate.name
    else chosen.value = candidate
  }
  /**
   * 짐 수정이 불러온 짐의 이름과 품목을 넘긴다. 폼을 채운 뒤 부른다. 표준명이 이름과 같으면 고른 상태로 열 일이 없다.
   * 충돌로 다시 채워 미리보기 조건이 그대로면 미리보기를 다시 받지 않으므로 지금 판정으로 바로 연다.
   */
  function restore(name: string, candidate: CatalogCandidate | null) {
    saved = candidate && candidate.name !== name ? { name, candidate } : null
    if (preview.value) reopen(preview.value)
  }
  /** 저장 요청에 보낼 품목 ID. 고르지 않았거나 고른 뒤 이름을 다른 이름으로 고쳤으면 undefined. */
  const catalogItemId = computed(() => picked.value?.catalogItemId)
  // 사전에 없다고 판정받은 이름. 고른 품목을 잊어 미리보기를 다시 받는 동안에도 이름 확인을 그대로 둔다.
  const unmatchedName = ref<string | null>(null)
  watch(preview, (next) => {
    if (next && !chosen.value)
      unmatchedName.value = !next.catalogMatched && next.carriage ? form.value.name.trim() : null
  })
  const nameCheck = computed<'unmatched' | 'chosen' | null>(() => {
    if (chosen.value) return 'chosen'
    return unmatchedName.value === form.value.name.trim() ? 'unmatched' : null
  })
  const checkedName = computed(() => chosen.value?.name ?? form.value.name.trim())
  /** 판정한 품목 이름과 고른 위치의 판정. 반입 규정 상세가 쓴다. 위치를 고르지 않았거나 항공편 없음이면 null. */
  const checked = computed(() => {
    const { location } = form.value
    const carriage = preview.value?.carriage
    if (!location || !carriage) return null
    return { name: checkedName.value, location, verdict: carriage[location] }
  })
  /** 지금 입력으로 받은 세 위치의 판정. 저장할 때 여는 시트가 쓴다. 다시 받는 중이거나 항공편 없음이면 null. */
  const judged = computed(() => {
    const carriage = preview.value?.carriage
    return fresh.value && carriage ? { name: checkedName.value, carriage } : null
  })
  /** 고른 위치의 반입 안내. 위치를 고르지 않았거나 항공편 없음이면 null. */
  const notice = computed(() => {
    const { location } = form.value
    const verdict = checked.value?.verdict ?? null
    // 고른 품목이 금지면 위치 아래 빨간 한 줄, 조건부 허용은 노란 상자 그대로(log 12/22).
    // 이름 확인이 보이면 같은 뜻의 회색 줄은 뺀다.
    if (location && chosen.value && verdict?.result === 'FORBIDDEN') {
      // 위치 때문이 아닌 금지는 내 짐 줄과 같은 문구로 알린다(log 12/23 '내 짐 줄의 금지 문구').
      const code = verdict.reasons[0]?.code
      const other = code === 'PROHIBITED' || code === 'QUANTITY_EXCEEDED'
      const text = other ? verdictText(verdict, location) : BLOCKED_TEXT[location]
      return { kind: 'blocked', text } as const
    }
    const next = carriageNotice(verdict)
    return next?.kind === 'unknown' && nameCheck.value ? null : next
  })
  return {
    estimatedG,
    estimated,
    notice,
    checked,
    judged,
    chosen,
    nameCheck,
    choose,
    restore,
    catalogItemId,
    catalogOff,
  }
}
