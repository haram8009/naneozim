import type { components } from '@/api/schema'
type TripTitle = Pick<components['schemas']['TripSummary'], 'tripName' | 'destination'>

/** 여행명을 따로 받기 전에 만든 방은 원래 제목을 유지한다. */
export function tripTitle(trip: TripTitle): string {
  return trip.tripName ?? `${trip.destination} 여행`
}

export function tripNameTooLong(name: string) {
  return [...name.trim()].length > 30
}

const kg = new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 1 })

/** 짐 위치의 화면 이름(GLOSSARY). */
export const LOCATION_LABELS = {
  CABIN: '기내',
  CHECKED: '위탁',
  ON_BODY: '몸에 지님',
} as const satisfies Record<components['schemas']['ItemLocation'], string>

/** 그램(`weightG`)을 화면의 kg로. 소수 한 자리, 딱 떨어지면 정수. */
export function formatKg(weightG: number): string {
  return `${kg.format(weightG / 1000)} kg`
}

/** 합계와 허용량을 '0.6 / 7 kg'로. */
export function formatKgOf(totalG: number, limitG: number): string {
  return `${kg.format(totalG / 1000)} / ${formatKg(limitG)}`
}

/** 가방 막대 폭(%). 100을 넘지 않고, 허용량이 0kg이면 짐이 있을 때 가득, 없을 때 비어 있다. */
export function barPercent(totalG: number, limitG: number): number {
  if (limitG === 0) return totalG > 0 ? 100 : 0
  return Math.min(100, (totalG / limitG) * 100)
}

/** 퍼센트. 소수점을 버리고, 전체가 0이면 0이다(S8). */
export function floorPercent(count: number, total: number): number {
  return total === 0 ? 0 : Math.floor((count / total) * 100)
}

/** 짐 무게 글자. 모르면 null, 어림값이면 '예상 '을 붙인다. */
export function formatItemWeight(item: {
  weightG: number | null
  weightEstimated: boolean
}): string | null {
  if (item.weightG === null) return null
  return item.weightEstimated ? `예상 ${formatKg(item.weightG)}` : formatKg(item.weightG)
}

const grams = new Intl.NumberFormat('ko-KR')

/** 짐 하나의 항목 합계를 g로. 천 단위로 끊는다. 가방 합계와 허용량은 formatKg를 쓴다. */
export function formatG(weightG: number): string {
  return `${grams.format(weightG)} g`
}

/** 그램을 짐 무게 칸(g)에 넣을 글자로. 모르면 빈칸. */
export function gInput(weightG: number | null): string {
  return weightG === null ? '' : String(weightG)
}

/** 짐 무게 칸의 g 글자를 정수로. 빈칸은 null, 0 이상 정수가 아니면 NaN. */
export function gramsFromInput(text: string): number | null {
  const trimmed = text.trim()
  if (trimmed === '') return null
  return /^\d+$/.test(trimmed) ? Number(trimmed) : NaN
}

/** 그램을 허용량 칸에 넣을 kg 글자로. 모르면 빈칸. */
export function kgInput(weightG: number | null): string {
  return weightG === null ? '' : String(weightG / 1000)
}

/** 허용량 칸의 kg 글자를 그램 정수로. 빈칸은 null, 숫자가 아니거나 음수면 NaN. */
export function gramsFromKgInput(text: string): number | null {
  const trimmed = text.trim()
  if (trimmed === '') return null
  const value = Number(trimmed)
  return Number.isFinite(value) && value >= 0 ? Math.round(value * 1000) : NaN
}

function parts(date: string) {
  const [, month, day] = date.split('-').map(Number)
  return { month: month!, day: day! }
}

/** 여행 날짜 'YYYY-MM-DD' 두 개를 '12월 3일 – 6일'로. */
export function formatTripDates(startDate: string, endDate: string): string {
  const start = parts(startDate)
  const end = parts(endDate)
  const from = `${start.month}월 ${start.day}일`
  if (startDate === endDate) return from
  const to = start.month === end.month ? `${end.day}일` : `${end.month}월 ${end.day}일`
  return `${from} – ${to}`
}

/** 방 정보의 일정(Figma 1399:7814). 두 날짜의 달을 모두 쓰고 '3박 4일'을 붙인다. */
export function formatTripPeriod(startDate: string, endDate: string): string {
  const start = parts(startDate)
  const end = parts(endDate)
  const from = `${start.month}월 ${start.day}일`
  const nights = Math.round((Date.parse(endDate) - Date.parse(startDate)) / 86_400_000)
  if (nights === 0) return `${from} · 당일치기`
  return `${from} – ${end.month}월 ${end.day}일 · ${nights}박 ${nights + 1}일`
}
