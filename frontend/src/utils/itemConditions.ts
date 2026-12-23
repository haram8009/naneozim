import type { components } from '@/api/schema'

/** 짐별 추가 조건과 서버가 묻는 조건(S25). */
export type ItemConditions = components['schemas']['ItemConditions']
export type ConditionField = components['schemas']['ConditionField']
export type ConditionStep = 'battery' | 'liquid' | 'tool' | 'blade'

export const CONDITION_TITLES: Record<ConditionStep, string> = {
  battery: '배터리 정보',
  liquid: '액체류 정보',
  tool: '공구 정보',
  blade: '날붙이 정보',
}

/** 물을 조건을 시트의 단계로 묶는다. 공구의 날 길이는 공구 단계에서 함께 받아 두 번 묻지 않는다. */
export function conditionSteps(fields: ConditionField[]): ConditionStep[] {
  const has = (...some: ConditionField[]) => some.some((field) => fields.includes(field))
  const tool = has('TOOL_TYPE', 'TOOL_LENGTH_CM')
  const steps: ConditionStep[] = []
  if (has('BATTERY_WH')) steps.push('battery')
  if (has('AEROSOL', 'CONTAINER_ML')) steps.push('liquid')
  if (tool) steps.push('tool')
  else if (has('BLADE_LENGTH_CM')) steps.push('blade')
  return steps
}

/** 넣은 조건 한 줄('10,000 mAh · 3.7 V'). 묻지 않는 조건은 빼고, 넣은 것이 없으면 빈 글자다. */
export function conditionSummary(fields: ConditionField[], conditions: ItemConditions | null) {
  const steps = conditionSteps(fields)
  const { batteryWh, batteryMah, batteryVoltage, containerMl, aerosol, ...rest } = conditions ?? {}
  const measure = (value: number | null | undefined, unit: string, name = '') =>
    value == null ? [] : [`${name}${value.toLocaleString('ko-KR')} ${unit}`]
  const parts: string[] = []
  if (steps.includes('battery'))
    parts.push(
      ...(batteryWh == null
        ? [...measure(batteryMah, 'mAh'), ...measure(batteryVoltage, 'V')]
        : measure(batteryWh, 'Wh')),
    )
  if (steps.includes('liquid')) {
    if (aerosol != null) parts.push(aerosol ? '스프레이' : '스프레이 아님')
    parts.push(...measure(containerMl, 'mL'))
  }
  if (steps.includes('tool') && rest.toolType)
    parts.push(rest.toolType === 'DRIVER' ? '드라이버' : '그 밖의 공구')
  if (steps.includes('tool') || steps.includes('blade'))
    parts.push(...measure(rest.bladeLengthCm, 'cm', '날 길이 '))
  if (steps.includes('tool')) parts.push(...measure(rest.toolLengthCm, 'cm', '총길이 '))
  return parts.join(' · ')
}

/** 입력 버튼의 글자('배터리 정보 입력'). 물을 조건이 없으면 null. */
export function conditionButtonLabel(fields: ConditionField[], conditions: ItemConditions | null) {
  const [first, ...rest] = conditionSteps(fields)
  if (!first) return null
  const title = rest.length > 0 ? '추가 정보' : CONDITION_TITLES[first]
  return `${title} ${conditionSummary(fields, conditions) ? '수정' : '입력'}`
}

/** 규정 상세의 '필요 정보'에 쓰는 이름 */
export const CONDITION_LABELS: Record<ConditionField, string> = {
  BATTERY_WH: '정격 용량',
  AEROSOL: '스프레이 여부',
  CONTAINER_ML: '용기 표시 용량',
  TOOL_TYPE: '공구 종류',
  BLADE_LENGTH_CM: '날 길이',
  TOOL_LENGTH_CM: '총길이',
}

/** 세 자리마다 넣은 쉼표만 뺀다. '3,7'처럼 소수점 대신 쓴 쉼표는 남겨 틀린 값으로 본다. */
const plain = (text: string) =>
  /^\d{1,3}(,\d{3})+(\.\d+)?$/.test(text.trim()) ? text.trim().replace(/,/g, '') : text.trim()

/** 용량·길이 칸. 0보다 크고 소수 둘째 자리까지, 999,999.99 이하. 맞지 않으면 null. */
export function decimalFromInput(text: string): number | null {
  const trimmed = plain(text)
  if (!/^\d{1,6}(\.\d{1,2})?$/.test(trimmed)) return null
  return Number(trimmed) || null
}

/** 정수 칸(ml, 개수). 1 이상 max 이하(서버의 int32까지). 맞지 않으면 null. */
export function countFromInput(text: string, max = 2147483647): number | null {
  const trimmed = plain(text)
  const value = Number(trimmed)
  return /^\d+$/.test(trimmed) && value >= 1 && value <= max ? value : null
}
