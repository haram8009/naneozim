import { gramsFromKgInput } from './format'

/**
 * 짐 추가·수정 칸을 보낼 수 있는지. 서버 규칙과 같다(api.md 짐 '입력 규칙'):
 * 이름은 앞뒤 공백을 뺀 1~20자, 수량은 1 이상 정수, 무게는 비었거나 0 이상.
 */
export function isValidItemForm(form: {
  name: string
  quantity: number | ''
  weightKg: string
}): boolean {
  const length = form.name.trim().length
  return (
    length >= 1 &&
    length <= 20 &&
    Number.isInteger(form.quantity) &&
    Number(form.quantity) >= 1 &&
    !Number.isNaN(gramsFromKgInput(form.weightKg))
  )
}
