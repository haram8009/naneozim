import { describe, expect, it } from 'vitest'
import type { components } from '@/api/schema'
import { verdictText } from '../carriage'
import { carriageReasonRows, carriageSources } from '../carriageDetail'

type Schemas = components['schemas']

const none = { note: null, sourceUrl: null, effectiveDate: null }

function reason(
  code: Schemas['CarriageReasonCode'],
  rest: Partial<Schemas['CarriageReason']> = {},
): Schemas['CarriageReason'] {
  return { code, ...none, totalQuantity: null, maxQuantity: null, ...rest }
}

function verdict(rest: Partial<Schemas['CarriageVerdict']>): Schemas['CarriageVerdict'] {
  return { result: 'FORBIDDEN', ...none, reasons: [], ...rest }
}

describe('verdictText', () => {
  it('금지는 내 짐 줄과 같은 문구를 쓴다', () => {
    const at = (code: Schemas['CarriageReasonCode'], rest = {}) =>
      verdictText(verdict({ reasons: [reason(code, rest)] }), 'CHECKED')
    expect(at('PROHIBITED')).toBe('비행기에 실을 수 없어요')
    expect(at('INVALID_LOCATION')).toBe('위탁에 넣을 수 없어요')
    expect(at('QUANTITY_EXCEEDED', { totalQuantity: 3, maxQuantity: 2 })).toBe(
      '수량을 1개 줄여 주세요',
    )
    expect(at('QUANTITY_EXCEEDED', { totalMl: 2500, maxMl: 2000 })).toBe(
      '용량 합계를 500 mL 줄여 주세요',
    )
  })

  it('정보가 없어서 모르는 것만 추가 정보 필요, 나머지는 확인 필요라고 쓴다', () => {
    const at = (code: Schemas['CarriageReasonCode']) =>
      verdictText(verdict({ result: 'NEEDS_REVIEW', reasons: [reason(code)] }), 'CABIN')
    expect(at('CONDITION_REQUIRED')).toBe('추가 정보 필요')
    expect(at('OUT_OF_SCOPE')).toBe('확인 필요')
  })
})

describe('carriageReasonRows', () => {
  it('겹친 사유를 받은 순서대로 모두 규칙 문구와 함께 보인다', () => {
    const reasons = [
      reason('INVALID_LOCATION', { note: '위탁 금지' }),
      reason('QUANTITY_EXCEEDED', { totalQuantity: 3, maxQuantity: 2 }),
    ]
    expect(carriageReasonRows(verdict({ note: '위탁 금지', reasons }))).toEqual([
      { key: 'INVALID_LOCATION', text: '이 위치에는 넣을 수 없어요.', note: '위탁 금지' },
      {
        key: 'QUANTITY_EXCEEDED',
        text: '내 짐을 합치면 3개로, 허용 수량은 2개예요.',
        note: null,
      },
    ])
  })

  it('용량 합계를 넘으면 개수 대신 용량으로 알린다', () => {
    const reasons = [reason('QUANTITY_EXCEEDED', { totalMl: 2500, maxMl: 2000 })]
    expect(carriageReasonRows(verdict({ reasons }))[0]!.text).toBe(
      '내 짐을 합치면 2,500 mL로, 허용 용량은 2,000 mL예요.',
    )
  })

  it('조건부 허용처럼 사유가 없으면 규칙 문구만, 문구도 없으면 아무것도 보이지 않는다', () => {
    expect(carriageReasonRows(verdict({ result: 'LIMITED', note: '1인 2개' }))).toEqual([
      { key: 'note', text: '1인 2개', note: null },
    ])
    expect(carriageReasonRows(verdict({}))).toEqual([])
  })
})

describe('carriageSources', () => {
  it('판정과 사유의 출처를 겹치지 않게 모으고, 출처가 없으면 비운다', () => {
    const a = { sourceUrl: 'https://example.com/a', effectiveDate: '2026-12-01' }
    const b = { sourceUrl: 'https://example.com/b', effectiveDate: null }
    const reasons = [reason('INVALID_LOCATION', a), reason('QUANTITY_EXCEEDED', b)]
    expect(carriageSources(verdict({ ...a, reasons }))).toEqual([a, b])
    expect(carriageSources(verdict({ reasons: [reason('UNMATCHED')] }))).toEqual([])
  })
})
