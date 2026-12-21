import { describe, expect, it } from 'vitest'
import { mockTripHome } from '@/mocks/handlers'
import { assigneeOptions, clearAssigneeBody } from '@/utils/assignee'

describe('담당자 고르기 줄', () => {
  const home = mockTripHome('tokyoTrip_42')

  it('맨 위에 아직 미정, 그 아래 멤버를 목록 순서로 둔다', () => {
    const options = assigneeOptions(home.members, home.sharedItems, home.me.memberId, null)
    expect(options.map((o) => o.label)).toEqual(['아직 미정', '시온 (나)', '하람', '민지', '준호'])
    expect(options[0]).toMatchObject({ memberId: null, hint: '가져갈 사람 없이 둬요' })
  })

  it('멤버마다 가져갈 공용 짐 수를 센다', () => {
    const options = assigneeOptions(home.members, home.sharedItems, home.me.memberId, null)
    expect(options.slice(1).map((o) => o.hint)).toEqual([
      '가져갈 공용 짐 2개',
      '가져갈 공용 짐 1개',
      '가져갈 공용 짐 2개',
      '가져갈 공용 짐 1개',
    ])
  })

  it('지금 가져가는 사람에게는 그것을 앞에 붙인다', () => {
    const options = assigneeOptions(home.members, home.sharedItems, home.me.memberId, 2)
    expect(options.find((o) => o.memberId === 2)?.hint).toBe('지금 가져가는 사람 · 공용 짐 1개')
  })

  it('멤버 색은 멤버 목록 순서를 따른다', () => {
    const options = assigneeOptions(home.members, home.sharedItems, home.me.memberId, null)
    expect(options.slice(1).map((o) => o.colorIndex)).toEqual([0, 1, 2, 3])
  })
})

describe('담당을 비울까요? 본문', () => {
  it('다른 멤버면 그 이름으로 쓴다 (Figma 1127:6823)', () => {
    expect(clearAssigneeBody('하람', false)).toBe(
      '하람 님 짐에서 빠지고 가져갈 사람이 없는 짐이 돼요.',
    )
  })

  it("나면 내 짐이라고 쓴다 (log 12/11 '내 담당 비우기 문구')", () => {
    expect(clearAssigneeBody('시온', true)).toBe('내 짐에서 빠지고 가져갈 사람이 없는 짐이 돼요.')
  })
})
