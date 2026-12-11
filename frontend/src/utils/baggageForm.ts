import type { components } from '@/api/schema'
import { gramsFromKgInput, kgInput } from './format'

type Baggage = components['schemas']['BaggageResponse']
type UpdateBaggageRequest = components['schemas']['UpdateBaggageRequest']

/** 수하물 허용량 화면의 칸. 무게는 사람이 넣은 kg 글자 그대로 둔다. */
export interface BaggageFormValue {
  noFlight: boolean
  cabinKg: string
  checkedKg: string
  bagWeightKg: string
}

/** 허용량·가방 무게의 범위 0~100kg(log 12/09 '허용량·가방 무게 범위'). */
const MAX_G = 100_000

/**
 * 받은 허용량으로 칸을 채운다. 정한 적이 없으면 비행기 타요에 빈 칸이다.
 * 미리 채운 값을 그대로 저장하지 않게 예시 글자만 보인다(log '수하물 허용량 첫 입력').
 */
export function baggageForm(baggage: Baggage | null): BaggageFormValue {
  if (!baggage || baggage.noFlight) {
    return { noFlight: baggage?.noFlight ?? false, cabinKg: '', checkedKg: '', bagWeightKg: '' }
  }
  return {
    noFlight: false,
    cabinKg: kgInput(baggage.cabinAllowanceG),
    checkedKg: kgInput(baggage.checkedAllowanceG),
    bagWeightKg: kgInput(baggage.bagWeightG),
  }
}

/** kg 글자를 그램으로. 빈칸·숫자 아님·범위 밖은 NaN. */
function grams(text: string): number {
  const value = gramsFromKgInput(text)
  return value !== null && value <= MAX_G ? value : NaN
}

/**
 * 보낼 요청. 기내·위탁은 꼭 넣고 가방 무게는 비우면 0이다(S18).
 * 칸이 비었거나 범위를 넘으면 보낼 수 없어 null이다.
 */
export function baggageRequest(form: BaggageFormValue): UpdateBaggageRequest | null {
  if (form.noFlight) return { noFlight: true }
  const cabinAllowanceG = grams(form.cabinKg)
  const checkedAllowanceG = grams(form.checkedKg)
  const bagWeightG = form.bagWeightKg.trim() === '' ? 0 : grams(form.bagWeightKg)
  if ([cabinAllowanceG, checkedAllowanceG, bagWeightG].some(Number.isNaN)) return null
  return { noFlight: false, cabinAllowanceG, checkedAllowanceG, bagWeightG }
}
