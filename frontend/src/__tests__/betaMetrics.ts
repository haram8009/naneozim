export type SentEvent = { event: string; properties: Record<string, unknown> }

/**
 * docs/plan/beta-analytics.md의 '동의 표본 집계식'. 분모가 0이면 미판정(null)이다.
 * 실제와 모의를 섞지 않게 한 분류의 사건만 쓴다. 분류가 없는 사건은 어느 쪽에도 넣지 않는다(#707).
 */
export function betaMetrics(all: SentEvent[], cohort: 'REAL' | 'DEMO') {
  const events = all.filter((e) => e.properties.betaCohort === cohort)
  const count = (name: string) => events.filter((e) => e.event === name).length
  const per100 = (name: string, base: string) =>
    count(base) ? (100 * count(name)) / count(base) : null
  // 숫자 값이 있는 사건만 쓰고 0은 넣는다.
  const average = (name: string, key: string) => {
    const values = events
      .filter((e) => e.event === name)
      .map((e) => e.properties[key])
      .filter((value) => typeof value === 'number')
    return values.length ? values.reduce((sum, value) => sum + value, 0) / values.length : null
  }
  return {
    averageSeconds: average('item_added', 'durationSeconds'),
    candidateSaveRate: per100('match_saved', 'match_chosen'),
    checkedPerPhoto: average('photo_applied', 'checkedCount'),
    editedPer100: per100('item_edited', 'item_added'),
    deletedPer100: per100('item_deleted', 'item_added'),
  }
}
