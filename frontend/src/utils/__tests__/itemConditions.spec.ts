import { describe, expect, it } from 'vitest'
import {
  conditionSteps,
  conditionSummary,
  countFromInput,
  decimalFromInput,
} from '../itemConditions'

describe('추가 조건 입력값 (#443)', () => {
  it.each([
    ['0.01', 0.01],
    ['999999.99', 999999.99],
    [' 10,000 ', 10000],
    ['0', null],
    ['1.234', null],
    ['1000000', null],
    ['3,7', null],
    ['1e3', null],
    ['', null],
  ])('용량·길이 %j는 %j로 읽는다', (text, value) => {
    expect(decimalFromInput(text)).toBe(value)
  })

  it.each([
    ['1', 1],
    ['100,000', 100000],
    ['100001', null],
    ['0', null],
    ['1.5', null],
  ])('용기 용량 %j는 %j로 읽는다', (text, value) => {
    expect(countFromInput(text, 100000)).toBe(value)
  })

  it('물을 조건을 순서대로 묶고 공구의 날 길이를 두 번 묻지 않는다', () => {
    expect(conditionSteps(['BLADE_LENGTH_CM', 'CONTAINER_ML', 'BATTERY_WH', 'AEROSOL'])).toEqual([
      'battery',
      'liquid',
      'blade',
    ])
    expect(conditionSteps(['TOOL_TYPE', 'BLADE_LENGTH_CM'])).toEqual(['tool'])
    expect(conditionSteps([])).toEqual([])
  })
})

describe('conditionSummary', () => {
  it('묻는 조건만 단위와 함께 한 줄로 보인다', () => {
    const all = { batteryMah: 20000, batteryVoltage: 3.7, aerosol: true, containerMl: 1500 }
    expect(conditionSummary(['BATTERY_WH'], all)).toBe('20,000 mAh · 3.7 V')
    expect(conditionSummary(['AEROSOL', 'CONTAINER_ML'], all)).toBe('스프레이 · 1,500 mL')
    expect(conditionSummary(['BATTERY_WH'], { ...all, batteryWh: 99.99 })).toBe('99.99 Wh')
    expect(conditionSummary(['TOOL_TYPE'], { toolType: 'DRIVER', bladeLengthCm: 6 })).toBe(
      '드라이버 · 날 길이 6 cm',
    )
    expect(conditionSummary(['BATTERY_WH'], null)).toBe('')
  })
})
