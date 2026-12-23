import type { components } from '@/api/schema'
import { canMoveTo, FIX_ORDER, LOCATIONS, verdictText, type Bags, type Location } from './carriage'
import { LOCATION_LABELS } from './format'
import { withTopicParticle } from './josa'

type Schemas = components['schemas']

/** 저장할 때 고치게 할 것 하나. 위치를 먼저, 그다음 수량을 묻는다. */
export type CarriageFix =
  | {
      kind: 'location'
      title: string
      options: { value: Location; label: string; disabled: boolean }[]
      /** 처음 골라 둘 위치 */
      initial: Location
    }
  | {
      kind: 'quantity'
      title: string
      description: string
      /** 이 수량으로 바꾸면 한도 안이다. 이미 가진 것만으로 한도가 찼으면 null */
      changeTo: number | null
    }

const CANNOT = {
  CABIN: '기내에 넣을 수 없어요',
  CHECKED: '위탁할 수 없어요',
  ON_BODY: '몸에 지닐 수 없어요',
} as const

/** 수량을 줄여도 풀리지 않는 금지인지. 이런 위치는 옮길 곳으로 고를 수 없다. */
export function blocked({ result, reasons }: Schemas['CarriageVerdict']) {
  if (result !== 'FORBIDDEN') return false
  return reasons.length === 0 || reasons.some(({ code }) => LOCATION_CODES.has(code))
}
const LOCATION_CODES = new Set<Schemas['CarriageReasonCode']>([
  'PROHIBITED',
  'INVALID_LOCATION',
  'CONDITION_NOT_MET',
])

/**
 * 짐을 저장하기 전에 물을 것(log 12/23 '위치 변경·수량 초과 시트', '이미 한도가 찬 수량 초과 시트').
 * 세 위치가 모두 금지면 바꿀 곳이 없어 묻지 않는다. 저장을 막는 것은 S25에서 한다.
 * `bags`는 이 짐을 뺀 가방 합계와 허용량이다.
 */
export function carriageFix({
  name,
  location,
  quantity,
  weightG,
  carriage,
  bags,
}: {
  name: string
  location: Location
  quantity: number
  weightG: number | null
  carriage: Schemas['CarriageByLocation']
  bags: Bags | null
}): CarriageFix | null {
  const verdict = carriage[location]
  if (blocked(verdict)) {
    const open = LOCATIONS.filter((value) => !blocked(carriage[value]))
    const entry = { item: { weightG, quantity }, carriage }
    const initial = FIX_ORDER.find((value) => canMoveTo(value, entry, bags)) ?? open[0]
    if (!initial) return null
    return {
      kind: 'location',
      title: `${withTopicParticle(name)} ${CANNOT[location]}`,
      options: LOCATIONS.map((value) => ({
        value,
        label: LOCATION_LABELS[value],
        disabled: !open.includes(value),
      })),
      initial,
    }
  }
  const over = verdict.reasons.find(({ code }) => code === 'QUANTITY_EXCEEDED')
  if (!over || over.totalQuantity === null || over.maxQuantity === null) return null
  const { totalQuantity: total, maxQuantity: max } = over
  const mine = total - quantity
  if (mine >= max) {
    return {
      kind: 'quantity',
      title: `이미 ${mine}개를 챙겨서 더 넣을 수 없어요`,
      description: `허용 수량은 ${max}개예요.`,
      changeTo: null,
    }
  }
  return {
    kind: 'quantity',
    title: verdictText({ ...verdict, reasons: [over] }, location),
    description: `${mine > 0 ? `기존 ${mine}개와 합치면` : '지금'} ${total}개로, 허용 수량은 ${max}개예요.`,
    changeTo: max - mine,
  }
}
