import type { components } from '@/api/schema'
import { formatKg, LOCATION_LABELS } from './format'

type Schemas = components['schemas']
type Item = Schemas['ItemResponse']
type ConfirmIssue = Schemas['ConfirmIssue']
export type Location = NonNullable<Item['location']>

/**
 * 짐 줄의 보조 글씨 자리에 대신 보이는 문제. 빨강은 막히거나 금지일 때, 주황은 확인할 때.
 * `fixTo`가 있으면 그 위치로 바로 옮기는 버튼을 붙인다('기내로').
 */
export interface ItemIssue {
  text: string
  tone: 'danger' | 'warn'
  fixTo?: Location
}

export const LOCATIONS = ['CABIN', 'CHECKED', 'ON_BODY'] as const
export const FIX_ORDER = ['CABIN', 'ON_BODY'] as const

/** 옮긴 뒤 무게를 셈할 가방 합계와 허용량 */
export type Bags = Pick<Schemas['MyItemsResponse'], 'bag' | 'baggage'>

/**
 * 바로 옮겨도 되는 위치인지(log 12/23 "'기내로' 버튼의 조건"). 허용이나 조건부 허용이어야 하고,
 * 기내는 옮긴 뒤 무게가 허용량 안이어야 한다. 무게나 허용량을 모르면 안 된다고 본다.
 */
export function canMoveTo(
  location: (typeof FIX_ORDER)[number],
  {
    item,
    carriage,
  }: Pick<Schemas['MyItem'], 'carriage'> & {
    item: Pick<Item, 'weightG' | 'quantity'>
  },
  bags: Bags | null,
) {
  const result = carriage?.[location].result
  if (result !== 'ALLOWED' && result !== 'LIMITED') return false
  if (location === 'ON_BODY') return true
  const limitG = bags?.baggage?.cabinAllowanceG ?? null
  if (!bags || item.weightG === null || limitG === null) return false
  return bags.bag.cabinTotalG + item.weightG * item.quantity <= limitG
}

/** 금지 문구. 첫 번째 사유를 따른다(log 12/23 '내 짐 줄의 금지 문구'). */
function forbiddenText({ reasons: [reason] }: Schemas['CarriageVerdict'], location: Location) {
  if (reason?.code === 'PROHIBITED') return '비행기에 실을 수 없어요'
  if (reason?.code === 'QUANTITY_EXCEEDED') {
    // 개수가 아니라 용량 합계가 넘은 때다(S25).
    if (reason.totalMl !== undefined && reason.maxMl !== undefined)
      return `용량 합계를 ${(reason.totalMl - reason.maxMl).toLocaleString('ko-KR')} mL 줄여 주세요`
    const over = (reason.totalQuantity ?? 0) - (reason.maxQuantity ?? 0)
    return `수량을 ${over}개 줄여 주세요`
  }
  return `${LOCATION_LABELS[location]}에 넣을 수 없어요`
}

/** 반입 규정 상세의 판정 한 줄. 정보를 넣으면 풀리는 확인 필요는 '추가 정보 필요'(Figma 1471:54605). */
export function verdictText(verdict: Schemas['CarriageVerdict'], location: Location): string {
  switch (verdict.result) {
    case 'FORBIDDEN':
      return forbiddenText(verdict, location)
    case 'LIMITED':
      return '조건이 있어요'
    case 'NEEDS_REVIEW':
      return verdict.reasons[0]?.code === 'CONDITION_REQUIRED' ? '추가 정보 필요' : '확인 필요'
    default:
      return '넣을 수 있어요'
  }
}

/**
 * 짐 하나의 문제(log 12/13 '내 짐 줄의 문제 문구', '위치를 고르지 않은 위험 품목').
 * 확정을 막는 것을 먼저 보이고, 그다음 지금 위치의 반입 판정을 본다.
 * 막는 것은 서버가 준 `confirmBlockers`를 따른다(항공편 없음이면 위치를 고르지 않아도 막지 않는다).
 * 금지 문구는 첫 번째 사유를 따른다(log 12/23 '내 짐 줄의 금지 문구').
 */
export function itemIssue(
  entry: Schemas['MyItem'],
  blockers: ConfirmIssue[],
  bags: Bags & Pick<Schemas['MyItemsResponse'], 'confirmWarnings'>,
): ItemIssue | null {
  const { item, carriage } = entry
  const blocked = (type: ConfirmIssue['type']) =>
    blockers.some((issue) => issue.type === type && issue.itemId === item.id)
  if (blocked('LOCATION_REQUIRED')) return { text: '어디에 넣을지 골라 주세요', tone: 'danger' }
  if (blocked('WEIGHT_MISSING')) return { text: '무게를 넣어 주세요', tone: 'danger' }
  if (!carriage || !item.location) return null
  const verdict = carriage[item.location]
  switch (verdict.result) {
    case 'FORBIDDEN': {
      const text = forbiddenText(verdict, item.location)
      const code = verdict.reasons[0]?.code
      if (code === 'PROHIBITED' || code === 'QUANTITY_EXCEEDED') return { text, tone: 'danger' }
      // 바로 고칠 곳은 기내 → 몸에 지님 차례로 옮겨도 되는 첫 위치. 없으면 버튼 없이.
      const fixTo = FIX_ORDER.find((location) => canMoveTo(location, entry, bags))
      return fixTo ? { text, tone: 'danger', fixTo } : { text, tone: 'danger' }
    }
    case 'LIMITED':
      // 입력 조건을 충족한 짐도 상세 안내용 판정은 LIMITED로 남는다.
      return bags.confirmWarnings.some(
        (warning) => warning.itemId === item.id && warning.type === 'CARRIAGE_LIMITED',
      )
        ? { text: '조건이 있어요', tone: 'warn' }
        : null
    case 'NEEDS_REVIEW':
      return { text: verdictText(verdict, item.location), tone: 'warn' }
    default:
      return null
  }
}

/** 가방별 보기의 묶음. `location`이 null이면 위치를 아직 고르지 않은 짐이다. */
export interface BagGroup {
  location: Item['location']
  label: string
  items: Item[]
  /** 무게 × 수량의 합. 무게를 모르는 짐은 뺀다(S19). */
  totalG: number
}

const BAGS = LOCATIONS.map((location) => ({ location, label: LOCATION_LABELS[location] }))

/**
 * 기내 · 위탁 · 몸에 지님 차례로, 짐이 있는 묶음만(Figma 1127:5098). 위치가 없는 짐은 맨 위
 * '위치 고르기'에 두고, 항공편 없음이면 고를 필요가 없어 맨 아래 '위치 없음'에 둔다(log 12/13).
 */
export function groupByBag(items: Item[], { noFlight = false } = {}): BagGroup[] {
  const unset = { location: null, label: noFlight ? '위치 없음' : '위치 고르기' }
  const order = noFlight ? [...BAGS, unset] : [unset, ...BAGS]
  return order
    .map(({ location, label }) => {
      const grouped = items.filter((item) => item.location === location)
      const totalG = grouped.reduce((sum, item) => sum + (item.weightG ?? 0) * item.quantity, 0)
      return { location, label, items: grouped, totalG }
    })
    .filter((group) => group.items.length > 0)
}

/**
 * 묶음 제목 조각. 개수와 합계만 쓰고 허용량은 쓰지 않는다(log 12/05 '가방별 묶음 제목').
 * 몸에 지님은 '무게 제외'(Figma 1127:5098), 위치가 없는 묶음은 개수만.
 */
export function bagGroupTitle(group: BagGroup) {
  const count = group.items.length
  const detail =
    group.location === null
      ? null
      : group.location === 'ON_BODY'
        ? '무게 제외'
        : formatKg(group.totalG)
  return { label: group.label, count, detail }
}

/** 확인할 짐 시트의 한 줄. 이유는 빨강으로 보인다(log 12/06 '목록 확정 확인 시트'). */
export interface ConfirmWarningRow {
  entry?: Schemas['MyItem']
  key: string
  name: string
  reason: string
}

const WARNING_REASONS: Partial<Record<ConfirmIssue['type'], string>> = {
  CARRIAGE_FORBIDDEN: '넣을 수 없어요',
  CARRIAGE_LIMITED: '조건이 있어요',
  CARRIAGE_NEEDS_REVIEW: '확인 필요',
}

/**
 * `confirmWarnings`를 시트 줄로(Figma 1127:5452). 반입 경고는 짐 이름과 줄에 보인 문구,
 * 무게 초과는 넘은 가방마다 '기내'·'위탁'과 'N kg 넘어요'(log 12/13). 초과는 경고 하나로 오므로
 * 얼마나 넘었는지는 `bag`에서 읽는다(log 12/12 '무게 초과 경고').
 */
export function confirmWarningRows(response: Schemas['MyItemsResponse']): ConfirmWarningRow[] {
  return response.confirmWarnings.flatMap((warning): ConfirmWarningRow[] => {
    if (warning.type === 'OVERWEIGHT') {
      const { cabinOverG, checkedOverG } = response.bag
      return (
        [
          ['CABIN', cabinOverG],
          ['CHECKED', checkedOverG],
        ] as const
      )
        .filter(([, overG]) => overG > 0)
        .map(([location, overG]) => ({
          key: `over-${location}`,
          name: LOCATION_LABELS[location],
          reason: `${formatKg(overG)} 넘어요`,
        }))
    }
    const entry = response.items.find(({ item }) => item.id === warning.itemId)
    if (!entry) return []
    // 줄 문구('위탁에 넣을 수 없어요')를 쓰되, 줄에서 판정이 안 나와도 서버가 준 경고는 빼지 않는다.
    const reason = itemIssue(entry, [], response)?.text ?? WARNING_REASONS[warning.type]
    if (!reason) return []
    return [{ key: `item-${entry.item.id}`, name: entry.item.name, reason }]
  })
}

/** 짐 추가·수정에서 고른 위치의 반입 안내. `rule`은 노란 상자와 기준일 줄, `unknown`은 회색 한 줄. */
export type CarriageNotice =
  | { kind: 'rule'; note: string; effectiveDate: string | null }
  | { kind: 'unknown' }
  /** 이름 확인으로 고른 품목이 이 위치에 금지일 때 위치 칸 바로 아래 빨간 한 줄(log 12/22, Figma 1314:8051) */
  | { kind: 'blocked'; text: string }

/**
 * 고른 위치의 판정을 안내로(log 12/13 '짐 추가·수정의 반입 경고'). 규칙 문구가 있는 금지·조건부 허용·확인 필요는
 * 상자로, 규칙에 없는 이름의 확인 필요(문구 없음)는 회색 한 줄로. 허용·검사 불필요·판정 없음은 null.
 */
export function carriageNotice(verdict: Schemas['CarriageVerdict'] | null): CarriageNotice | null {
  if (!verdict || verdict.result === 'ALLOWED' || verdict.result === 'NOT_REQUIRED') return null
  const { note, effectiveDate } = verdict
  if (note) return { kind: 'rule', note, effectiveDate }
  return verdict.result === 'NEEDS_REVIEW' ? { kind: 'unknown' } : null
}

/** 끄는 중 놓을 곳 칸 하나(Figma 1127:5648). `lines`는 보조 글씨 줄, 비면 칸 이름만. */
export interface DropTarget {
  location: Location
  label: string
  lines: string[]
  /** `warn`은 넣을 수 없는 칸(주황 칸), `over`는 놓으면 허용량을 넘는 칸(무게 글씨만 주황), `current`는 지금 칸 */
  tone: 'normal' | 'warn' | 'over' | 'current'
}

const kgNumber = new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 1 })
const TOTAL_KEYS = { CABIN: 'cabinTotalG', CHECKED: 'checkedTotalG' } as const
const ALLOWANCE_KEYS = { CABIN: 'cabinAllowanceG', CHECKED: 'checkedAllowanceG' } as const

/**
 * 끄는 중 놓을 곳 세 칸(log 12/03 '위험 물품을 끌어 놓을 때', 12/14 '끄는 중 놓을 곳 문구').
 * 넣을 수 없는 칸도 막지 않고 '경고 후 / 들어가요', 가방 칸은 가방 합계가 '0.6 → 0.8 kg'로 바뀌는 것을,
 * 놓으면 허용량을 넘으면 그 글씨를 주황으로. 몸에 지님은 '무게에서 / 빠져요'. 무게 없는 짐은 가방 칸 글씨를 비운다.
 * 확정했으면 '옮기면 확정이 풀려요'를 덧붙이되 공용 짐은 풀리지 않아 뺀다(api.md S19).
 * 항공편 없음이면 위치가 필요 없어 끌지 않으므로 null.
 */
export function dropTargets(
  entry: Schemas['MyItem'],
  {
    bag,
    baggage,
    confirmedAt,
  }: Pick<Schemas['MyItemsResponse'], 'bag' | 'baggage' | 'confirmedAt'>,
): DropTarget[] | null {
  const { item, carriage } = entry
  if (baggage?.noFlight || !carriage) return null
  const unlocks = confirmedAt !== null && item.category !== 'SHARED'
  return LOCATIONS.map((location): DropTarget => {
    const label = LOCATION_LABELS[location]
    if (location === item.location)
      return { location, label, lines: ['지금 여기'], tone: 'current' }
    const target = ((): Omit<DropTarget, 'location' | 'label'> => {
      if (carriage[location].result === 'FORBIDDEN') {
        return { lines: ['경고 후', '들어가요'], tone: 'warn' }
      }
      if (location === 'ON_BODY') return { lines: ['무게에서', '빠져요'], tone: 'normal' }
      if (item.weightG === null) return { lines: [], tone: 'normal' }
      const fromG = bag[TOTAL_KEYS[location]]
      const toG = fromG + item.weightG * item.quantity
      const limitG = baggage?.[ALLOWANCE_KEYS[location]] ?? null
      const over = limitG !== null && toG > limitG
      return {
        lines: [`${kgNumber.format(fromG / 1000)} → ${formatKg(toG)}`],
        tone: over ? 'over' : 'normal',
      }
    })()
    if (unlocks) target.lines.push('옮기면 확정이 풀려요')
    return { location, label, ...target }
  })
}
