import { describe, expect, it } from 'vitest'
import type { components } from '@/api/schema'
import {
  bagGroupTitle,
  carriageNotice,
  confirmWarningRows,
  dropTargets,
  groupByBag,
  itemIssue,
} from '../carriage'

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
    catalogItem: null,
    conditions: null,
    ...overrides,
  }
}

function verdict(result: Result): Schemas['CarriageVerdict'] {
  return { result, note: null, sourceUrl: null, effectiveDate: null, reasons: [] }
}

function carriage(cabin: Result, checked: Result, onBody: Result): Schemas['CarriageByLocation'] {
  return { CABIN: verdict(cabin), CHECKED: verdict(checked), ON_BODY: verdict(onBody) }
}

const battery = carriage('LIMITED', 'FORBIDDEN', 'LIMITED')

/** 사유가 하나인 금지 판정 */
function because(
  code: Schemas['CarriageReasonCode'],
  quantity: Partial<Schemas['CarriageReason']> = {},
): Schemas['CarriageVerdict'] {
  const source = { note: null, sourceUrl: null, effectiveDate: null }
  const reason = { code, ...source, totalQuantity: null, maxQuantity: null, ...quantity }
  return { ...verdict('FORBIDDEN'), reasons: [reason] }
}

function everywhere(same: Schemas['CarriageVerdict']): Schemas['CarriageByLocation'] {
  return { CABIN: same, CHECKED: same, ON_BODY: same }
}

const bags = {
  confirmWarnings: [],
  baggage: { noFlight: false, cabinAllowanceG: 7000, checkedAllowanceG: 15000, bagWeightG: 0 },
  bag: { cabinTotalG: 600, checkedTotalG: 3500, cabinOverG: 0, checkedOverG: 0 },
}

describe('itemIssue', () => {
  it('지금 위치가 금지면 빨강으로 그 위치에 넣을 수 없다고 하고 기내로 옮기게 한다', () => {
    expect(itemIssue({ item: item(), carriage: battery }, [], bags)).toEqual({
      text: '위탁에 넣을 수 없어요',
      tone: 'danger',
      fixTo: 'CABIN',
    })
  })

  it('기내도 금지면 몸에 지님으로 옮기게 한다', () => {
    const knife = carriage('FORBIDDEN', 'ALLOWED', 'ALLOWED')
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: knife }, [], bags)).toEqual({
      text: '기내에 넣을 수 없어요',
      tone: 'danger',
      fixTo: 'ON_BODY',
    })
  })

  it('기내와 몸에 지님이 모두 금지면 옮길 곳을 주지 않는다', () => {
    const spray = carriage('FORBIDDEN', 'ALLOWED', 'FORBIDDEN')
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: spray }, [], bags)).toEqual({
      text: '기내에 넣을 수 없어요',
      tone: 'danger',
    })
  })

  it('사유가 전면 금지면 비행기에 실을 수 없다고 한다', () => {
    const gas = everywhere(because('PROHIBITED'))
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: gas }, [], bags)).toEqual({
      text: '비행기에 실을 수 없어요',
      tone: 'danger',
    })
  })

  it('조건부 허용 경고가 남은 짐은 주황으로 조건이 있다고 한다', () => {
    const entry = { item: item({ location: 'CABIN' }), carriage: battery }
    const confirmWarnings: Schemas['ConfirmIssue'][] = [{ type: 'CARRIAGE_LIMITED', itemId: 1 }]
    expect(itemIssue(entry, [], { ...bags, confirmWarnings })).toEqual({
      text: '조건이 있어요',
      tone: 'warn',
    })
  })

  it('NT28 확인 필요면 주황으로 확인 필요라고 한다', () => {
    const unknown = carriage('NEEDS_REVIEW', 'NEEDS_REVIEW', 'NEEDS_REVIEW')
    expect(itemIssue({ item: item(), carriage: unknown }, [], bags)).toEqual({
      text: '확인 필요',
      tone: 'warn',
    })
  })

  it('정보가 없어 모르면 주황으로 추가 정보 필요라고 한다', () => {
    const unknown = everywhere({ ...because('CONDITION_REQUIRED'), result: 'NEEDS_REVIEW' })
    expect(itemIssue({ item: item(), carriage: unknown }, [], bags)).toEqual({
      text: '추가 정보 필요',
      tone: 'warn',
    })
  })

  it('허용이나 검사 불필요면 아무것도 보이지 않는다', () => {
    const fine = carriage('ALLOWED', 'NOT_REQUIRED', 'ALLOWED')
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: fine }, [], bags)).toBeNull()
    expect(itemIssue({ item: item(), carriage: fine }, [], bags)).toBeNull()
  })

  it('항공편 없음(판정 없음)이면 아무것도 보이지 않는다', () => {
    expect(itemIssue({ item: item(), carriage: null }, [], bags)).toBeNull()
  })

  it('위치를 고르라고 막혔으면 빨강으로 위치를 고르라고 한다', () => {
    const entry = { item: item({ id: 7, location: null }), carriage: battery }
    expect(itemIssue(entry, [{ type: 'LOCATION_REQUIRED', itemId: 7 }], bags)).toEqual({
      text: '어디에 넣을지 골라 주세요',
      tone: 'danger',
    })
  })

  it('항공편 없음으로 막히지 않았으면 위치가 없어도 아무것도 보이지 않는다', () => {
    expect(itemIssue({ item: item({ location: null }), carriage: null }, [], bags)).toBeNull()
  })

  it('무게가 없어 막혔으면 빨강으로 무게를 넣으라고 한다', () => {
    const fine = carriage('NOT_REQUIRED', 'NOT_REQUIRED', 'NOT_REQUIRED')
    const entry = { item: item({ id: 7, weightG: null }), carriage: fine }
    expect(itemIssue(entry, [{ type: 'WEIGHT_MISSING', itemId: 7 }], bags)).toEqual({
      text: '무게를 넣어 주세요',
      tone: 'danger',
    })
  })

  it('다른 짐의 막힘은 이 짐에 보이지 않는다', () => {
    const fine = carriage('NOT_REQUIRED', 'NOT_REQUIRED', 'NOT_REQUIRED')
    const entry = { item: item({ id: 7, weightG: null }), carriage: fine }
    expect(itemIssue(entry, [{ type: 'WEIGHT_MISSING', itemId: 8 }], bags)).toBeNull()
  })

  it('수량을 넘으면 세 위치가 모두 금지여도 줄일 개수를 알린다', () => {
    const over = everywhere(because('QUANTITY_EXCEEDED', { totalQuantity: 5, maxQuantity: 2 }))
    expect(itemIssue({ item: item({ location: 'CABIN' }), carriage: over }, [], bags)).toEqual({
      text: '수량을 3개 줄여 주세요',
      tone: 'danger',
    })
  })

  it('위치 금지와 수량 초과가 겹치면 첫 번째 사유를 보이고, 옮겨도 금지라 버튼은 없다', () => {
    const quantity = because('QUANTITY_EXCEEDED', { totalQuantity: 3, maxQuantity: 2 })
    const both = { ...everywhere(quantity), CHECKED: because('INVALID_LOCATION') }
    both.CHECKED.reasons.push(...quantity.reasons)
    expect(itemIssue({ item: item(), carriage: both }, [], bags)).toEqual({
      text: '위탁에 넣을 수 없어요',
      tone: 'danger',
    })
  })

  it('확인 필요나 검사 불필요인 위치로는 옮기게 하지 않는다', () => {
    for (const result of ['NEEDS_REVIEW', 'NOT_REQUIRED'] as const) {
      const unsure = carriage(result, 'FORBIDDEN', result)
      expect(itemIssue({ item: item(), carriage: unsure }, [], bags)).not.toHaveProperty('fixTo')
    }
  })

  it('기내로 옮긴 무게가 허용량과 같으면 기내로, 1g이라도 넘으면 몸에 지님으로 옮기게 한다', () => {
    const entry = { item: item({ weightG: 200, quantity: 2 }), carriage: battery }
    const at = (cabinTotalG: number) => ({ ...bags, bag: { ...bags.bag, cabinTotalG } })
    expect(itemIssue(entry, [], at(6600))?.fixTo).toBe('CABIN')
    expect(itemIssue(entry, [], at(6601))?.fixTo).toBe('ON_BODY')
  })

  it('무게나 허용량을 모르면 기내로 옮기게 하지 않는다', () => {
    const unknownWeight = { item: item({ weightG: null }), carriage: battery }
    expect(itemIssue(unknownWeight, [], bags)?.fixTo).toBe('ON_BODY')
    const entry = { item: item(), carriage: battery }
    expect(itemIssue(entry, [], { ...bags, baggage: null })?.fixTo).toBe('ON_BODY')
  })

  it('기내는 무게를 넘고 몸에 지님은 금지면 버튼이 없다', () => {
    const entry = {
      item: item({ weightG: 8000 }),
      carriage: carriage('ALLOWED', 'FORBIDDEN', 'FORBIDDEN'),
    }
    expect(itemIssue(entry, [], bags)).not.toHaveProperty('fixTo')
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

describe('confirmWarningRows', () => {
  function response(
    items: Schemas['MyItem'][],
    warnings: Schemas['ConfirmIssue'][],
    bag: Partial<Schemas['BagSummary']> = {},
  ): Schemas['MyItemsResponse'] {
    return {
      items,
      baggage: { noFlight: false, cabinAllowanceG: 7000, checkedAllowanceG: 3000, bagWeightG: 0 },
      bag: { cabinTotalG: 0, checkedTotalG: 0, cabinOverG: 0, checkedOverG: 0, ...bag },
      confirmedAt: null,
      confirmBlockers: [],
      confirmWarnings: warnings,
      betaCohort: null,
    }
  }

  it('반입 경고는 짐 이름과 줄과 같은 이유로 한 줄씩 둔다', () => {
    const body = response(
      [
        { item: item({ id: 1, name: '보조배터리' }), carriage: battery },
        {
          item: item({ id: 2, name: '샴푸' }),
          carriage: carriage('NEEDS_REVIEW', 'NEEDS_REVIEW', 'NEEDS_REVIEW'),
        },
      ],
      [
        { type: 'CARRIAGE_FORBIDDEN', itemId: 1 },
        { type: 'CARRIAGE_NEEDS_REVIEW', itemId: 2 },
      ],
    )
    expect(confirmWarningRows(body)).toEqual([
      { key: 'item-1', name: '보조배터리', reason: '위탁에 넣을 수 없어요' },
      { key: 'item-2', name: '샴푸', reason: '확인 필요' },
    ])
  })

  it('수량을 넘은 짐은 시트에도 줄일 개수를 쓴다', () => {
    const over = everywhere(because('QUANTITY_EXCEEDED', { totalQuantity: 3, maxQuantity: 2 }))
    const body = response(
      [{ item: item(), carriage: over }],
      [{ type: 'CARRIAGE_FORBIDDEN', itemId: 1 }],
    )
    expect(confirmWarningRows(body)[0]?.reason).toBe('수량을 1개 줄여 주세요')
  })

  it('NT58 NT66 무게 초과는 넘은 가방마다 이름 자리에 기내·위탁, 이유에 넘은 무게를 쓴다', () => {
    const body = response([], [{ type: 'OVERWEIGHT', itemId: null }], {
      cabinOverG: 500,
      checkedOverG: 800,
    })
    expect(confirmWarningRows(body)).toEqual([
      { key: 'over-CABIN', name: '기내', reason: '0.5 kg 넘어요' },
      { key: 'over-CHECKED', name: '위탁', reason: '0.8 kg 넘어요' },
    ])
  })

  it('NT58 한 가방만 넘으면 그 가방만 쓴다', () => {
    const body = response([], [{ type: 'OVERWEIGHT', itemId: null }], { checkedOverG: 800 })
    expect(confirmWarningRows(body).map((row) => row.name)).toEqual(['위탁'])
  })

  it('줄에서 판정을 다시 못 하는 경고도 빼지 않고 경고 종류로 이유를 쓴다', () => {
    const body = response(
      [{ item: item({ id: 1, name: '샴푸', location: null }), carriage: battery }],
      [{ type: 'CARRIAGE_LIMITED', itemId: 1 }],
    )
    expect(confirmWarningRows(body)).toEqual([
      { key: 'item-1', name: '샴푸', reason: '조건이 있어요' },
    ])
  })

  it('경고가 없으면 비어 있다', () => {
    expect(confirmWarningRows(response([], []))).toEqual([])
  })
})

describe('carriageNotice', () => {
  const rule = (result: Result, note: string | null): Schemas['CarriageVerdict'] => ({
    result,
    note,
    sourceUrl: note && 'https://example.com/rule',
    effectiveDate: note && '2026-12-12',
    reasons: [],
  })

  it('규칙 문구가 있는 금지·조건부 허용·확인 필요는 상자로 문구와 기준일을 준다', () => {
    for (const result of ['FORBIDDEN', 'LIMITED', 'NEEDS_REVIEW'] as const) {
      expect(carriageNotice(rule(result, '위탁 수하물에 넣을 수 없어요'))).toEqual({
        kind: 'rule',
        note: '위탁 수하물에 넣을 수 없어요',
        effectiveDate: '2026-12-12',
      })
    }
  })

  it('NT28 규칙에 없는 이름의 확인 필요는 회색 한 줄로 알린다', () => {
    expect(carriageNotice(rule('NEEDS_REVIEW', null))).toEqual({ kind: 'unknown' })
  })

  it('허용·검사 불필요와 판정 없음(항공편 없음, 위치 안 고름)은 아무것도 보이지 않는다', () => {
    expect(carriageNotice(rule('ALLOWED', '1인 2개'))).toBeNull()
    expect(carriageNotice(rule('NOT_REQUIRED', null))).toBeNull()
    expect(carriageNotice(null)).toBeNull()
  })
})

describe('dropTargets', () => {
  const bag = { cabinTotalG: 600, checkedTotalG: 3500, cabinOverG: 0, checkedOverG: 0 }
  const baggage = {
    noFlight: false,
    cabinAllowanceG: 7000,
    checkedAllowanceG: 15000,
    bagWeightG: 0,
  }
  const base = { bag, baggage, confirmedAt: null }
  const allowed = carriage('ALLOWED', 'ALLOWED', 'ALLOWED')
  const byLocation = (targets: ReturnType<typeof dropTargets>) =>
    Object.fromEntries((targets ?? []).map((target) => [target.location, target]))

  it('기내·위탁·몸에 지님 차례로 세 칸을 둔다', () => {
    const targets = dropTargets({ item: item({ location: 'CABIN' }), carriage: allowed }, base)
    expect(targets?.map((target) => target.label)).toEqual(['기내', '위탁', '몸에 지님'])
  })

  it('가방 칸은 놓으면 바뀌는 무게를, 몸에 지님은 무게에서 빠진다고 보인다(Figma 1127:5648)', () => {
    const entry = { item: item({ location: null }), carriage: allowed }
    const { CABIN, CHECKED, ON_BODY } = byLocation(dropTargets(entry, base))
    expect(CABIN).toMatchObject({ lines: ['0.6 → 0.8 kg'], tone: 'normal' })
    expect(CHECKED).toMatchObject({ lines: ['3.5 → 3.7 kg'], tone: 'normal' })
    expect(ON_BODY).toMatchObject({ lines: ['무게에서', '빠져요'], tone: 'normal' })
  })

  it('무게는 수량만큼 더한다', () => {
    const entry = { item: item({ location: 'ON_BODY', quantity: 3 }), carriage: allowed }
    expect(byLocation(dropTargets(entry, base)).CABIN?.lines).toEqual(['0.6 → 1.2 kg'])
  })

  it('넣을 수 없는 칸은 막지 않고 주황으로 경고 후 들어간다고 한다', () => {
    const entry = { item: item({ location: 'CABIN' }), carriage: battery }
    expect(byLocation(dropTargets(entry, base)).CHECKED).toMatchObject({
      lines: ['경고 후', '들어가요'],
      tone: 'warn',
    })
  })

  it('놓으면 허용량을 넘는 칸은 무게 변화 글씨만 주황으로 보인다', () => {
    const entry = { item: item({ location: 'CHECKED', weightG: 6500 }), carriage: allowed }
    expect(byLocation(dropTargets(entry, base)).CABIN).toMatchObject({
      lines: ['0.6 → 7.1 kg'],
      tone: 'over',
    })
  })

  it('지금 들어 있는 칸은 지금 여기로 둔다', () => {
    const entry = { item: item({ location: 'CHECKED' }), carriage: battery }
    expect(byLocation(dropTargets(entry, base)).CHECKED).toMatchObject({
      lines: ['지금 여기'],
      tone: 'current',
    })
  })

  it('무게가 없는 짐은 가방 칸의 보조 글씨를 비운다', () => {
    const entry = { item: item({ location: 'ON_BODY', weightG: null }), carriage: allowed }
    const { CABIN, CHECKED } = byLocation(dropTargets(entry, base))
    expect(CABIN?.lines).toEqual([])
    expect(CHECKED?.lines).toEqual([])
  })

  it('허용량을 정하지 않았으면 넘는지 보지 않는다', () => {
    const entry = { item: item({ location: 'CHECKED', weightG: 9000 }), carriage: allowed }
    const targets = dropTargets(entry, { ...base, baggage: null })
    expect(byLocation(targets).CABIN?.tone).toBe('normal')
  })

  it('NT23 확정했으면 다른 칸에 옮기면 확정이 풀린다고 덧붙인다', () => {
    const entry = { item: item({ location: 'CABIN' }), carriage: allowed }
    const { CABIN, CHECKED, ON_BODY } = byLocation(
      dropTargets(entry, { ...base, confirmedAt: '2026-12-14T01:00:00Z' }),
    )
    expect(CHECKED?.lines).toEqual(['3.5 → 3.7 kg', '옮기면 확정이 풀려요'])
    expect(ON_BODY?.lines).toEqual(['무게에서', '빠져요', '옮기면 확정이 풀려요'])
    expect(CABIN?.lines).toEqual(['지금 여기'])
  })

  it('공용 짐은 위치를 바꿔도 확정이 풀리지 않아 덧붙이지 않는다', () => {
    const entry = { item: item({ category: 'SHARED', location: 'CABIN' }), carriage: allowed }
    const targets = dropTargets(entry, { ...base, confirmedAt: '2026-12-14T01:00:00Z' })
    expect(byLocation(targets).CHECKED?.lines).toEqual(['3.5 → 3.7 kg'])
  })

  it('항공편 없음이면 끌지 않아 칸이 없다', () => {
    const entry = { item: item({ location: null }), carriage: null }
    const noFlight = { ...baggage, noFlight: true, cabinAllowanceG: null, checkedAllowanceG: null }
    expect(dropTargets(entry, { ...base, baggage: noFlight })).toBeNull()
  })
})
