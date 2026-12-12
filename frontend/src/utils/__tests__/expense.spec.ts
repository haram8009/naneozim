import { describe, expect, it } from 'vitest'
import {
  amountError,
  amountFromInput,
  expenseFields,
  isDraftValid,
  newIdempotencyKey,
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

  it('NT40 범위 밖 금액이면 1명당 금액을 계산하지 않는다', () => {
    expect(shareSummary(100_000_001, 4, '시온', 4)).toBe('4명 전원')
    expect(shareSummary(100_000_001, 3, '시온', 4)).toBe('3명')
  })
})

describe('amountFromInput', () => {
  it('쉼표와 공백을 빼고 원 정수로 바꾼다', () => {
    expect(amountFromInput('100,000')).toBe(100000)
    expect(amountFromInput(' 1 000 ')).toBe(1000)
  })

  it('NT40 음수와 소수는 다른 금액으로 바꾸지 않고 거부한다', () => {
    expect(amountFromInput('-1')).toBeUndefined()
    expect(amountFromInput('1.5')).toBeUndefined()
    expect(amountFromInput('-1.5')).toBeUndefined()
  })

  it('비어 있으면 null이다', () => {
    expect(amountFromInput('')).toBeNull()
    expect(amountFromInput(' , ')).toBeNull()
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

  it('항목 길이는 서버처럼 문자(코드 포인트)로 센다', () => {
    expect(isDraftValid({ ...draft, title: '🍜'.repeat(20) })).toBe(true)
    expect(isDraftValid({ ...draft, title: '🍜'.repeat(21) })).toBe(false)
  })
})

describe('expenseFields', () => {
  it('보낼 값을 만들고 항목의 앞뒤 공백을 지운다', () => {
    expect(
      expenseFields({
        amountWon: 40000,
        title: ' 저녁 식사 ',
        payerMemberId: 1,
        shareMemberIds: [1, 2],
      }),
    ).toEqual({ amountWon: 40000, title: '저녁 식사', payerMemberId: 1, shareMemberIds: [1, 2] })
  })

  it('금액이 없으면 보낼 값을 만들지 않는다', () => {
    expect(
      expenseFields({ amountWon: null, title: '저녁', payerMemberId: 1, shareMemberIds: [1] }),
    ).toBeNull()
  })
})

describe('newIdempotencyKey', () => {
  const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/

  it('부를 때마다 다른 UUID v4를 만든다', () => {
    const a = newIdempotencyKey()
    expect(a).toMatch(uuid)
    expect(newIdempotencyKey()).not.toBe(a)
  })

  it('randomUUID가 없는 http 주소에서도 UUID v4를 만든다', () => {
    const original = crypto.randomUUID
    Object.defineProperty(crypto, 'randomUUID', { value: undefined, configurable: true })
    try {
      expect(newIdempotencyKey()).toMatch(uuid)
    } finally {
      Object.defineProperty(crypto, 'randomUUID', { value: original, configurable: true })
    }
  })
})
