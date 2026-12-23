import type { components } from '@/api/schema'
import { gramsFromInput } from './format'

type Item = components['schemas']['ItemResponse']

/** 짐 추가·수정 화면의 칸. 무게는 1개의 g 글자, 수량은 1 이상 정수(Stepper). */
export interface ItemFormValue {
  name: string
  quantity: number
  weightText: string
  category: Item['category']
  location: Item['location']
}

/** 위탁 허용량을 0으로 설정한 여행에서만 기내를 먼저 고른다(NT68). */
export function defaultLocation(baggage?: components['schemas']['BaggageResponse'] | null) {
  return !baggage?.noFlight && baggage?.checkedAllowanceG === 0 ? 'CABIN' : 'CHECKED'
}

/** 새 짐은 수량 1, 개인, 위탁으로 시작한다. 수정할 때는 저장된 위치(미정 포함)를 쓴다. */
export function emptyItemForm(): ItemFormValue {
  return {
    name: '',
    quantity: 1,
    weightText: '',
    category: 'PERSONAL',
    location: defaultLocation(),
  }
}

/** 짐 이름이 앞뒤 공백을 뺀 1~20자인지. */
export function isValidItemName(name: string): boolean {
  const { length } = name.trim()
  return length >= 1 && length <= 20
}

/**
 * 짐 추가·수정 칸을 보낼 수 있는지. 서버 규칙과 같다(api.md 짐 '입력 규칙'):
 * 이름은 앞뒤 공백을 뺀 1~20자, 수량은 1 이상 정수, 무게는 비었거나 0 이상 정수(g).
 */
export function isValidItemForm(form: {
  name: string
  quantity: number
  weightText: string
}): boolean {
  return (
    isValidItemName(form.name) &&
    Number.isInteger(form.quantity) &&
    form.quantity >= 1 &&
    !Number.isNaN(gramsFromInput(form.weightText))
  )
}
