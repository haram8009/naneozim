import type { components } from '@/api/schema'

type Row = components['schemas']['PhotoAnalysisRow']
type Item = components['schemas']['ItemResponse']
const normalize = (name: string) => name.normalize('NFC').toLowerCase().replace(/\s/g, '')
export function draft(row: Row) {
  const { name, quantity } = row
  return { original: row, name, quantity, targets: [] as string[], key: Symbol() }
}
export const targetKey = (item: Item) => item.id + '-' + item.version
export function match(row: ReturnType<typeof draft>, items: Item[]) {
  const { name, quantity, original, targets } = row
  const label = normalize(name)
  const edited = label !== normalize(original.name)
  const candidates = items.filter((item) =>
    edited
      ? [item.name, item.catalogItem?.name ?? ''].some((n) => label && normalize(n) === label)
      : original.candidates.some((c) => c.itemId === item.id && c.version === item.version),
  )
  const valid = label && quantity && Number.isInteger(quantity) && quantity > 0
  const auto = !original.uncertain && (edited || candidates.length === original.candidates.length)
  const single = candidates.length === 1 && candidates[0]?.quantity === quantity
  const selected = targets.length
    ? items.filter((i) => targets.includes(targetKey(i)))
    : auto && single
      ? candidates
      : []
  let status = '확인 필요'
  if (valid) {
    if (targets.includes('new')) {
      if (targets.length === 1) status = '신규'
    } else if (selected.length && (!targets.length || selected.length === targets.length)) {
      status = selected.every((i) => i.checked) ? '이미 체크' : '체크 예정'
    } else if (!targets.length && auto && !candidates.length) status = '신규'
  }
  return { row, candidates, selected, status }
}
