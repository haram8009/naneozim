import { describe, expect, it } from 'vitest'
import { isValidItemForm, isValidItemName } from '../itemForm'

const valid = { name: '카메라', quantity: 1, weightText: '' } as const

describe('isValidItemForm', () => {
  it('이름 1~20자, 수량 1 이상 정수, 무게는 비었거나 0 이상이면 맞다', () => {
    expect(isValidItemForm(valid)).toBe(true)
    expect(isValidItemForm({ ...valid, name: '가'.repeat(20), weightText: '0' })).toBe(true)
  })

  it('앞뒤 공백을 뺀 이름이 비었거나 20자를 넘으면 틀리다', () => {
    expect(isValidItemForm({ ...valid, name: '   ' })).toBe(false)
    expect(isValidItemForm({ ...valid, name: '가'.repeat(21) })).toBe(false)
  })

  it('이름은 앞뒤 공백을 빼고 센다', () => {
    expect(isValidItemName(` ${'가'.repeat(20)} `)).toBe(true)
    expect(isValidItemName(' ')).toBe(false)
  })

  it('수량이 1보다 작거나 정수가 아니면 틀리다', () => {
    expect(isValidItemForm({ ...valid, quantity: 0 })).toBe(false)
    expect(isValidItemForm({ ...valid, quantity: 1.5 })).toBe(false)
  })

  it('무게가 숫자가 아니거나 음수, 소수면 틀리다', () => {
    expect(isValidItemForm({ ...valid, weightText: '0.2' })).toBe(false)
    expect(isValidItemForm({ ...valid, weightText: '0,2' })).toBe(false)
    expect(isValidItemForm({ ...valid, weightText: '-1' })).toBe(false)
  })
})
