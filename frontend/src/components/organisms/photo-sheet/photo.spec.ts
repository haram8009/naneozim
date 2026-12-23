import { expect, it } from 'vitest'
import { mockMyItems } from '@/mocks/handlers'
import { draft, match, reviewRows, targetKey } from './photo'

it('같은 짐을 가리키는 두 인식 행은 이름을 바꾼 경우에도 직접 지정한다', () => {
  const item = mockMyItems().items.find(({ item }) => item.category === 'PERSONAL')!.item
  const source = {
    name: item.name,
    quantity: item.quantity,
    uncertain: false,
    candidates: [{ itemId: item.id, version: item.version }],
  }
  const first = draft(source)
  const second = draft(source)
  const review = () => reviewRows([first, second], [item]).map((r) => r.status)
  expect(review()).toEqual(['확인 필요', '확인 필요'])
  second.original = { ...source, name: '다른 이름', candidates: [] }
  expect(review()).toEqual(['확인 필요', '확인 필요'])
  first.targets = [targetKey(item)]
  expect(review()).toEqual(['체크 예정', '확인 필요'])
})

it('폴링으로 같은 이름의 짐이 생기면 자동 배정을 멈춘다', () => {
  const item = mockMyItems().items.find(({ item }) => item.category === 'PERSONAL')!.item
  const row = draft({
    name: item.name,
    quantity: item.quantity,
    uncertain: false,
    candidates: [{ itemId: item.id, version: item.version }],
  })
  expect(match(row, [item, { ...item, id: 999 }]).selected).toEqual([])
})

it('복수 후보나 버전 변경, 불확실한 수량은 직접 확인할 때만 배정한다', () => {
  const item = mockMyItems().items.find(({ item }) => item.category === 'PERSONAL')!.item
  const items = [item, { ...item, id: 992 }]
  const row = draft({
    name: item.name,
    quantity: item.quantity,
    uncertain: false,
    candidates: items.map(({ id, version }) => ({ itemId: id, version })),
  })
  expect(match(row, items).selected).toEqual([])
  row.targets = items.map(targetKey)
  expect(match(row, items).selected).toEqual(items)
  expect(match(row, [item]).status).toBe('확인 필요')
  row.targets = []
  row.original.candidates.pop()
  expect(match(row, [{ ...item, version: item.version + 1 }]).status).toBe('확인 필요')
  row.original.uncertain = true
  expect(match(row, [item]).selected).toEqual([])
  row.quantity = null
  row.targets = ['new']
  expect(match(row, [item]).status).toBe('확인 필요')
  row.quantity = 2147483648
  expect(match(row, [item]).status).toBe('확인 필요')
})
