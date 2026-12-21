import { describe, expect, it } from 'vitest'
import {
  distributionScenarios,
  type Answer,
  type Location,
  type Scenario,
  type ScenarioItem,
  type ScenarioMember,
} from '../distribution'

/**
 * 기준 답안을 손으로 적은 값과 따로, 계산 규칙(ai-integrated-wbs.md 2장, ai-distribution-proposal.md 3장)대로
 * 모든 배정을 따져 본 결과와 대조한다. 규칙을 바꾸면 이 계산과 시나리오의 답을 함께 고친다.
 */

type Choice = { item: ScenarioItem; memberId: number; location: Location | null }

const LOCATION_ORDER: Location[] = ['CABIN', 'CHECKED']

function blockersOf(s: Scenario): Answer['blockers'] {
  const blockers: Answer['blockers'] = []
  const unconfirmed = s.members.filter((m) => !m.confirmed).map((m) => m.id)
  if (unconfirmed.length) blockers.push({ code: 'NOT_ALL_CONFIRMED', memberIds: unconfirmed })
  const undecided = s.items.filter((i) => i.assigneeId === null)
  if (undecided.length === 0) blockers.push({ code: 'NOTHING_TO_ASSIGN' })
  const noWeight = undecided.filter((i) => i.weightG === null).map((i) => i.id)
  if (noWeight.length) blockers.push({ code: 'WEIGHT_MISSING', itemIds: noWeight })
  return blockers
}

function locationsFor(item: ScenarioItem, member: ScenarioMember): (Location | null)[] {
  if (!member.flight) return [null]
  return LOCATION_ORDER.filter(
    (l) =>
      item.locations.includes(l) && !(l === 'CHECKED' && member.flight!.checkedAllowanceG === 0),
  )
}

function allowedMember(item: ScenarioItem, member: ScenarioMember): boolean {
  if (item.maxPerMember === undefined) return true
  return (item.ownedCount?.[member.id] ?? 0) + item.quantity <= item.maxPerMember
}

function loads(s: Scenario, choices: Choice[]) {
  return s.members.map((m) => {
    let cabin = m.flight?.cabinG ?? 0
    let checked = m.flight?.checkedG ?? 0
    let total = m.totalG
    for (const c of choices) {
      if (c.memberId !== m.id) continue
      const w = c.item.weightG! * c.item.quantity
      total += w
      if (c.location === 'CABIN') cabin += w
      if (c.location === 'CHECKED') checked += w
    }
    return { m, cabin, checked, total }
  })
}

function overG(s: Scenario, choices: Choice[]): number {
  return loads(s, choices)
    .filter((l) => l.m.flight)
    .reduce(
      (sum, l) =>
        sum +
        Math.max(0, l.cabin - l.m.flight!.cabinAllowanceG) +
        Math.max(0, l.checked - l.m.flight!.checkedAllowanceG),
      0,
    )
}

/** 작을수록 좋다. 사전순으로 비교한다. */
function score(s: Scenario, choices: Choice[]): number[] {
  const ls = loads(s, choices)
  if (s.members.every((m) => !m.flight)) {
    const totals = ls.map((l) => l.total)
    return [Math.max(...totals) - Math.min(...totals)]
  }
  const flying = ls.filter((l) => l.m.flight)
  const minResidual = Math.min(
    ...flying.map(
      (l) => l.m.flight!.cabinAllowanceG - l.cabin + (l.m.flight!.checkedAllowanceG - l.checked),
    ),
  )
  return [overG(s, choices), -minResidual]
}

/** 안정적인 순서: 짐 번호 순으로 (멤버 순서, 위치 순서)가 앞선 쪽. */
function order(s: Scenario, choices: Choice[]): number[] {
  return choices.flatMap((c) => [
    s.members.findIndex((m) => m.id === c.memberId),
    c.location === null ? -1 : LOCATION_ORDER.indexOf(c.location),
  ])
}

function lexLess(a: number[], b: number[]): boolean {
  for (let i = 0; i < Math.min(a.length, b.length); i++) if (a[i] !== b[i]) return a[i]! < b[i]!
  return a.length < b.length
}

function solve(s: Scenario): Answer {
  const blockers = blockersOf(s)
  if (blockers.length) return { blockers, assignments: [], excluded: [] }

  const undecided = s.items.filter((i) => i.assigneeId === null).sort((a, b) => a.id - b.id)
  const excluded = undecided
    .filter((i) => i.ruleUnconfirmed)
    .map((i) => ({ itemId: i.id, reason: 'RULE_UNCONFIRMED' as const }))
  const targets = undecided.filter((i) => !i.ruleUnconfirmed)
  const options = targets.map((item) =>
    s.members
      .filter((m) => allowedMember(item, m))
      .flatMap((m) =>
        locationsFor(item, m).map((location) => ({ item, memberId: m.id, location })),
      ),
  )
  const noCandidate = targets.filter((_, i) => options[i]!.length === 0)
  if (noCandidate.length) {
    return {
      blockers: [],
      assignments: [],
      excluded: [
        ...excluded,
        ...noCandidate.map((i) => ({ itemId: i.id, reason: 'NO_CANDIDATE' as const })),
      ],
    }
  }

  let best: Choice[] | null = null
  const walk = (i: number, picked: Choice[]) => {
    if (i === options.length) {
      if (!best) return void (best = [...picked])
      const a = score(s, picked)
      const b = score(s, best)
      const better =
        lexLess(a, b) || (a.join() === b.join() && lexLess(order(s, picked), order(s, best)))
      if (better) best = [...picked]
      return
    }
    for (const c of options[i]!) walk(i + 1, [...picked, c])
  }
  walk(0, [])

  const chosen: Choice[] = best ?? []
  return {
    blockers: [],
    assignments: chosen.map((c) => ({
      itemId: c.item.id,
      memberId: c.memberId,
      location: c.location,
    })),
    excluded,
    overG: { before: overG(s, []), after: overG(s, chosen) },
  }
}

describe('분담판 자동 분배 시나리오', () => {
  it('시나리오 ID가 겹치지 않는다', () => {
    const ids = distributionScenarios.map((s) => s.id)
    expect(new Set(ids).size).toBe(ids.length)
  })

  it.each(distributionScenarios.map((s) => [`${s.id} ${s.title}`, s] as const))(
    '%s: 기준 답안이 전수 계산과 같다',
    (_, s) => {
      expect(solve(s)).toEqual(s.expected)
    },
  )

  it('C01: 네 조합의 합산 초과가 분배 제안 1장의 표와 같다', () => {
    const s = distributionScenarios.find((x) => x.id === 'C01')!
    const [tripod, towel] = s.items
    const combos = s.combos!.map(({ tripodTo, towelTo }) =>
      overG(s, [
        { item: tripod!, memberId: tripodTo, location: 'CHECKED' },
        { item: towel!, memberId: towelTo, location: 'CHECKED' },
      ]),
    )
    expect(combos).toEqual(s.combos!.map((c) => c.overG))
  })
})
