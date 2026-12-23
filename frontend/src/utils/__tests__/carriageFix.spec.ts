import { describe, expect, it } from 'vitest'
import type { components } from '@/api/schema'
import { mockCarriagePreview, mockMyItems } from '@/mocks/handlers'
import { carriageFix } from '../carriageFix'

type Verdict = components['schemas']['CarriageVerdict']

const { bag, baggage } = mockMyItems()
const { carriage } = mockCarriagePreview('보조배터리')
const none = { note: null, sourceUrl: null, effectiveDate: null }
const base = {
  name: '보조배터리',
  location: 'CHECKED',
  quantity: 1,
  weightG: 200,
  carriage,
} as const

function initial(over: object) {
  const fix = carriageFix({ ...base, bags: { bag, baggage }, ...over })
  return fix?.kind === 'location' ? fix.initial : null
}

describe('carriageFix', () => {
  it('기내에 넣으면 허용량을 넘거나 무게를 모르면 몸에 지님을 먼저 골라 둔다', () => {
    expect(initial({})).toBe('CABIN')
    expect(initial({ weightG: 6500 })).toBe('ON_BODY')
    expect(initial({ weightG: null })).toBe('ON_BODY')
    expect(initial({ bags: null })).toBe('ON_BODY')
  })

  it('기내와 몸에 지님이 금지면 위탁을 골라 둔다', () => {
    const allowed: Verdict = { result: 'ALLOWED', ...none, reasons: [] }
    const swapped = { CABIN: carriage.CHECKED, ON_BODY: carriage.CHECKED, CHECKED: allowed }
    expect(initial({ location: 'CABIN', carriage: swapped })).toBe('CHECKED')
  })

  it('세 위치가 모두 금지거나 고른 위치에 넣을 수 있으면 묻지 않는다', () => {
    const { CHECKED } = carriage
    const everywhere = { CABIN: CHECKED, CHECKED, ON_BODY: CHECKED }
    expect(carriageFix({ ...base, bags: null, carriage: everywhere })).toBeNull()
    expect(carriageFix({ ...base, bags: null, location: 'CABIN' })).toBeNull()
  })

  it('기존 짐 없이 넘으면 합친다는 말을 빼고 알린다', () => {
    const over = mockCarriagePreview('보조배터리', 3).carriage
    expect(
      carriageFix({ ...base, bags: null, location: 'CABIN', quantity: 3, carriage: over }),
    ).toMatchObject({
      title: '수량을 1개 줄여 주세요',
      description: '지금 3개로, 허용 수량은 2개예요.',
      changeTo: 2,
    })
  })
})
