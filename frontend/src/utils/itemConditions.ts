/**
 * 짐별 추가 조건(S25). 백엔드 명세 `ItemConditions`·`ConditionField`와 같은 모양이다.
 * 명세가 main에 들어오면(#442) 생성 타입으로 바꾼다.
 */
export interface ItemConditions {
  batteryWh?: number | null
  batteryMah?: number | null
  batteryVoltage?: number | null
  containerMl?: number | null
  aerosol?: boolean | null
  bladeLengthCm?: number | null
  toolType?: 'DRIVER' | 'OTHER' | null
  toolLengthCm?: number | null
}
export type ConditionField =
  'BATTERY_WH' | 'AEROSOL' | 'CONTAINER_ML' | 'TOOL_TYPE' | 'BLADE_LENGTH_CM' | 'TOOL_LENGTH_CM'
export type ConditionStep = 'battery' | 'liquid' | 'tool' | 'blade'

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
