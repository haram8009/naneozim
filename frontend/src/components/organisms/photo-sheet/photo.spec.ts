import { expect, it } from 'vitest'
import { mockMyItems } from '@/mocks/handlers'
import { draft, match, targetKey } from './photo'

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
})
