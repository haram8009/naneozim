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
  const server = edited ? [] : original.candidates
  const exact = items.filter(
    (item) =>
      [item.name, item.catalogItem?.name ?? ''].some((n) => label && normalize(n) === label) ||
      server.some((c) => c.itemId === item.id && c.version === item.version),
  )
  const catalog = new Set(
    exact.flatMap((i) => (i.catalogItem ? [i.catalogItem.catalogItemId] : [])),
  )
  const candidates = items.filter(
    (item) =>
      exact.includes(item) || (item.catalogItem && catalog.has(item.catalogItem.catalogItemId)),
  )
  const valid =
    label && quantity && Number.isInteger(quantity) && quantity > 0 && quantity <= 2147483647
  // 편집한 이름은 서버 별칭을 모른다. 일치하지 않으면 신규 여부도 직접 정한다.
  const unchanged =
    candidates.length === server.length &&
    server.every((c) => candidates.some((i) => i.id === c.itemId && i.version === c.version))
  const auto = !original.uncertain && (edited ? candidates.length === 1 : unchanged)
  const single = candidates.length === 1 && candidates[0]?.quantity === quantity
  const selected = targets.length
    ? items.filter((i) => targets.includes(targetKey(i)))
    : auto && single
      ? candidates
      : []
  let status = '확인 필요'
  if (targets[0] === 'skip') status = '건너뜀'
  else if (valid) {
    if (targets.includes('new')) {
      if (targets.length === 1) status = '신규'
    } else if (selected.length && (!targets.length || selected.length === targets.length)) {
      status = selected.every((i) => i.checked) ? '이미 체크' : '체크 예정'
    } else if (!targets.length && auto && !candidates.length) status = '신규'
  }
  const mismatch =
    valid && candidates.length === 1 && candidates[0]?.quantity !== quantity
      ? candidates[0]
      : undefined
  return { row, candidates, selected, status, mismatch }
}

export function reviewRows(rows: ReturnType<typeof draft>[], items: Item[]) {
  const results = rows.map((row) => match(row, items))
  // 수동 지정한 행은 유지하고, 같은 후보를 공유하는 다른 행의 자동 배정만 해제한다.
  const seen = new Set<number>()
  const duplicates = new Set<number>()
  for (const { row, candidates, selected } of results) {
    for (const item of row.targets.length ? selected : candidates) {
      if (seen.has(item.id)) duplicates.add(item.id)
      seen.add(item.id)
    }
  }
  for (const result of results) {
    if (!result.row.targets.length && result.selected.some((item) => duplicates.has(item.id))) {
      result.status = '확인 필요'
      result.selected = []
    }
  }
  return results
}
