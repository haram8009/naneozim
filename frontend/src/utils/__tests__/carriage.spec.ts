import { describe, expect, it } from 'vitest'
import type { components } from '@/api/schema'
import { bagGroupTitle, groupByBag, itemIssue } from '../carriage'

type Schemas = components['schemas']
type Item = Schemas['ItemResponse']
type Result = Schemas['CarriageResult']

function item(overrides: Partial<Item> = {}): Item {
  return {
    id: 1,
    category: 'PERSONAL',
    name: '보조배터리',
    quantity: 1,
    weightG: 200,
    weightEstimated: false,
    location: 'CHECKED',
    checked: false,
    version: 0,
    visible: false,
    needsPurchase: null,
    assigneeMemberId: null,
    purchaseExpense: null,
    ...overrides,
  }
}

function verdict(result: Result): Schemas['CarriageVerdict'] {
  return { result, note: null, sourceUrl: null, effectiveDate: null }
}

function carriage(cabin: Result, checked: Result, onBody: Result): Schemas['CarriageByLocation'] {
  return { CABIN: verdict(cabin), CHECKED: verdict(checked), ON_BODY: verdict(onBody) }
}

const battery = carriage('LIMITED', 'FORBIDDEN', 'LIMITED')

describe('itemIssue', () => {
  it('지금 위치가 금지면 빨강으로 그 위치에 넣을 수 없다고 하고 기내로 옮기게 한다', () => {
    expect(itemIssue({ item: item(), carriage: battery }, [])).toEqual({
      text: '위탁에 넣을 수 없어요',
      tone: 'danger',
      fixTo: 'CABIN',
    })
  })

  it('기내도 금지면 몸에 지님으로 옮기게 한다', () => {
    const knife = carriage('FORBIDDEN', 'ALLOWED', 'ALLOWED')
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: knife }, [])).toEqual({
      text: '기내에 넣을 수 없어요',
      tone: 'danger',
      fixTo: 'ON_BODY',
    })
  })

  it('기내와 몸에 지님이 모두 금지면 옮길 곳을 주지 않는다', () => {
    const spray = carriage('FORBIDDEN', 'ALLOWED', 'FORBIDDEN')
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: spray }, [])).toEqual({
      text: '기내에 넣을 수 없어요',
      tone: 'danger',
    })
  })

  it('모든 위치가 금지면 비행기에 실을 수 없다고 한다', () => {
    const gas = carriage('FORBIDDEN', 'FORBIDDEN', 'FORBIDDEN')
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: gas }, [])).toEqual({
      text: '비행기에 실을 수 없어요',
      tone: 'danger',
    })
  })

  it('조건부 허용이면 주황으로 조건이 있다고 한다', () => {
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: battery }, [])).toEqual({
      text: '조건이 있어요',
      tone: 'warn',
    })
  })

  it('NT28 확인 필요면 주황으로 확인 필요라고 한다', () => {
    const unknown = carriage('NEEDS_REVIEW', 'NEEDS_REVIEW', 'NEEDS_REVIEW')
    expect(itemIssue({ item: item(), carriage: unknown }, [])).toEqual({
      text: '확인 필요',
      tone: 'warn',
    })
  })

  it('허용이나 검사 불필요면 아무것도 보이지 않는다', () => {
    const fine = carriage('ALLOWED', 'NOT_REQUIRED', 'ALLOWED')
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: fine }, [])).toBeNull()
    expect(itemIssue({ item: item(), carriage: fine }, [])).toBeNull()
  })

  it('항공편 없음(판정 없음)이면 아무것도 보이지 않는다', () => {
    expect(itemIssue({ item: item(), carriage: null }, [])).toBeNull()
  })

  it('위치를 고르라고 막혔으면 빨강으로 위치를 고르라고 한다', () => {
    const entry = { item: item({ id: 7, location: null }), carriage: battery }
    expect(itemIssue(entry, [{ type: 'LOCATION_REQUIRED', itemId: 7 }])).toEqual({
      text: '어디에 넣을지 골라 주세요',
      tone: 'danger',
    })
  })

  it('항공편 없음으로 막히지 않았으면 위치가 없어도 아무것도 보이지 않는다', () => {
    expect(itemIssue({ item: item({ location: null }), carriage: null }, [])).toBeNull()
  })

  it('무게가 없어 막혔으면 빨강으로 무게를 넣으라고 한다', () => {
    const fine = carriage('NOT_REQUIRED', 'NOT_REQUIRED', 'NOT_REQUIRED')
    const entry = { item: item({ id: 7, weightG: null }), carriage: fine }
    expect(itemIssue(entry, [{ type: 'WEIGHT_MISSING', itemId: 7 }])).toEqual({
      text: '무게를 넣어 주세요',
      tone: 'danger',
    })
  })

  it('다른 짐의 막힘은 이 짐에 보이지 않는다', () => {
    const fine = carriage('NOT_REQUIRED', 'NOT_REQUIRED', 'NOT_REQUIRED')
    const entry = { item: item({ id: 7, weightG: null }), carriage: fine }
    expect(itemIssue(entry, [{ type: 'WEIGHT_MISSING', itemId: 8 }])).toBeNull()
  })
})

describe('groupByBag', () => {
  it('위치 고르기 · 기내 · 위탁 · 몸에 지님 차례로 짐이 있는 묶음만 둔다', () => {
    const groups = groupByBag([
      item({ id: 1, location: 'CHECKED' }),
      item({ id: 2, location: null }),
      item({ id: 3, location: 'CABIN' }),
    ])
    expect(groups.map((g) => [g.label, g.items.map((i) => i.id)])).toEqual([
      ['위치 고르기', [2]],
      ['기내', [3]],
      ['위탁', [1]],
    ])
  })

  it('항공편 없음이면 위치 없는 짐을 맨 아래 위치 없음 묶음에 둔다', () => {
    const groups = groupByBag(
      [item({ id: 1, location: null }), item({ id: 2, location: 'CABIN' })],
      { noFlight: true },
    )
    expect(groups.map((g) => [g.label, g.items.map((i) => i.id)])).toEqual([
      ['기내', [2]],
      ['위치 없음', [1]],
    ])
    expect(bagGroupTitle(groups[1]!)).toEqual({ label: '위치 없음', count: 1, detail: null })
  })

  it('NT20 묶음 합계는 무게 × 수량이고 무게를 모르는 짐은 뺀다', () => {
    const [checked] = groupByBag([
      item({ id: 1, weightG: 300, quantity: 2 }),
      item({ id: 2, weightG: null }),
    ])
    expect(checked!.totalG).toBe(600)
  })
})

describe('bagGroupTitle', () => {
  it('가방 묶음은 개수와 합계를 쓴다', () => {
    const [group] = groupByBag([item({ weightG: 3500 }), item({ id: 2, weightG: 0 })])
    expect(bagGroupTitle(group!)).toEqual({ label: '위탁', count: 2, detail: '3.5 kg' })
  })

  it('몸에 지님은 무게 제외라고 쓴다', () => {
    const [group] = groupByBag([item({ location: 'ON_BODY' })])
    expect(bagGroupTitle(group!)).toEqual({ label: '몸에 지님', count: 1, detail: '무게 제외' })
  })

  it('위치 고르기는 개수만 쓴다', () => {
    const [group] = groupByBag([item({ location: null })])
    expect(bagGroupTitle(group!)).toEqual({ label: '위치 고르기', count: 1, detail: null })
  })
})
