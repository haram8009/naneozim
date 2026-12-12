import { describe, expect, it } from 'vitest'
import {
  amountError,
  amountFromInput,
  formatWon,
  isDraftValid,
  shareSummary,
  type ExpenseDraft,
} from '../expense'

describe('shareSummary', () => {
  it('나누어떨어지면 N명, 1명당 N원이다', () => {
    expect(shareSummary(30000, 4, '시온')).toBe('4명, 1명당 7,500원')
  })

  it('남는 원은 결제자가 부담한다고 붙인다', () => {
    expect(shareSummary(100000, 3, '시온')).toBe('3명, 1명당 33,333원 (남는 1원은 시온)')
  })

  it('금액이 없으면 모두 고른 때 N명 전원이다', () => {
    expect(shareSummary(null, 4, '시온', 4)).toBe('4명 전원')
    expect(shareSummary(0, 4, '시온', 4)).toBe('4명 전원')
  })

  it('금액이 없고 일부만 고르면 N명이다', () => {
    expect(shareSummary(null, 3, '시온', 4)).toBe('3명')
  })
})

describe('amountFromInput', () => {
  it('숫자만 남겨 원 정수로 바꾼다', () => {
    expect(amountFromInput('100,000')).toBe(100000)
    expect(amountFromInput('-1.5')).toBe(15)
  })

  it('숫자가 없으면 null이다', () => {
    expect(amountFromInput('')).toBeNull()
    expect(amountFromInput('원')).toBeNull()
  })
})

describe('amountError', () => {
  it('NT40 0원과 1억 1원은 오류, 1원과 1억 원은 통과다', () => {
    const message = '1원부터 1억 원까지 입력해 주세요'
    expect(amountError(0)).toBe(message)
    expect(amountError(100_000_001)).toBe(message)
    expect(amountError(1)).toBeNull()
    expect(amountError(100_000_000)).toBeNull()
  })

  it('아직 넣지 않은 금액은 오류로 보이지 않는다', () => {
    expect(amountError(null)).toBeNull()
  })
})

describe('isDraftValid', () => {
  const draft: ExpenseDraft = {
    amountWon: 40000,
    title: '저녁 식사',
    payerMemberId: 1,
    shareMemberIds: [1, 2],
  }

  it('금액·항목·나눌 사람이 맞으면 보낼 수 있다', () => {
    expect(isDraftValid(draft)).toBe(true)
  })

  it('NT40 금액이 범위 밖이거나 없으면 보낼 수 없다', () => {
    expect(isDraftValid({ ...draft, amountWon: 0 })).toBe(false)
    expect(isDraftValid({ ...draft, amountWon: null })).toBe(false)
    expect(isDraftValid({ ...draft, amountWon: 100_000_001 })).toBe(false)
  })

  it('NT40 나눌 사람이 0명이면 보낼 수 없다', () => {
    expect(isDraftValid({ ...draft, shareMemberIds: [] })).toBe(false)
  })

  it('앞뒤 공백을 지운 항목이 1~20자여야 한다', () => {
    expect(isDraftValid({ ...draft, title: '   ' })).toBe(false)
    expect(isDraftValid({ ...draft, title: 'ㄱ'.repeat(21) })).toBe(false)
    expect(isDraftValid({ ...draft, title: ` ${'ㄱ'.repeat(20)} ` })).toBe(true)
  })
})

describe('formatWon', () => {
  it('세 자리마다 쉼표를 찍는다', () => {
    expect(formatWon(1284000)).toBe('1,284,000')
  })
})
