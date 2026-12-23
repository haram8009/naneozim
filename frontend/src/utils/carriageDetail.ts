import type { components } from '@/api/schema'

type Schemas = components['schemas']
type Verdict = Schemas['CarriageVerdict']

/** 사유를 풀어 쓴 문장(openapi `CarriageReasonCode`의 설명). 수량 초과는 개수를 넣어 따로 쓴다. */
const REASON_TEXT: Record<Exclude<Schemas['CarriageReasonCode'], 'QUANTITY_EXCEEDED'>, string> = {
  PROHIBITED: '수량이나 조건과 관계없이 실을 수 없어요.',
  INVALID_LOCATION: '이 위치에는 넣을 수 없어요.',
  CONDITION_NOT_MET: '용량이나 길이가 이 위치의 기준에 맞지 않아요.',
  CONDITION_REQUIRED: '용량처럼 확인에 필요한 정보가 없어요.',
  UNMATCHED: '이름만으로는 반입 규칙을 확인할 수 없어요.',
  UNREVIEWED: '이 노선이나 위치의 규정은 아직 확인하지 않았어요.',
  OUT_OF_SCOPE: '이 규정이 내 여행에 적용되는지 확인하지 못했어요.',
  REVIEW_OVERDUE: '규정을 다시 확인할 때가 지났어요. 내용이 바뀌었을 수 있어요.',
}

/** 넘은 것이 개수인지 용량 합계인지(S25)에 따라 단위를 바꾼다. */
function exceededText(reason: Schemas['CarriageReason']) {
  if (reason.totalMl !== undefined && reason.maxMl !== undefined) {
    const [total, max] = [reason.totalMl, reason.maxMl].map((ml) => ml.toLocaleString('ko-KR'))
    return `내 짐을 합치면 ${total} mL로, 허용 용량은 ${max} mL예요.`
  }
  return `내 짐을 합치면 ${reason.totalQuantity}개로, 허용 수량은 ${reason.maxQuantity}개예요.`
}

export interface CarriageReasonRow {
  key: string
  text: string
  /** 규칙 문구 */
  note: string | null
}

/** 판정 사유를 모두(log 12/23 '반입 규정 상세의 내용'). 조건부 허용처럼 사유가 없으면 판정의 규칙 문구만. */
export function carriageReasonRows({ reasons, note }: Verdict): CarriageReasonRow[] {
  if (reasons.length === 0) return note ? [{ key: 'note', text: note, note: null }] : []
  return reasons.map((reason) => ({
    key: reason.code,
    text: reason.code === 'QUANTITY_EXCEEDED' ? exceededText(reason) : REASON_TEXT[reason.code],
    note: reason.note,
  }))
}

/** 판정과 사유의 출처를 겹치지 않게. 겹친 사유는 출처가 서로 다를 수 있다. */
export function carriageSources(verdict: Verdict) {
  const sources = new Map<string, { sourceUrl: string; effectiveDate: string | null }>()
  for (const { sourceUrl, effectiveDate } of [verdict, ...verdict.reasons]) {
    if (sourceUrl && !sources.has(sourceUrl)) sources.set(sourceUrl, { sourceUrl, effectiveDate })
  }
  return [...sources.values()]
}
