import type { components } from '@/api/schema'

const won = new Intl.NumberFormat('ko-KR')

/** 원 정수를 '583,000'으로. '원'은 붙이지 않는다. */
export function formatWon(amountWon: number): string {
  return won.format(amountWon)
}

/** 차액(`balanceWon`)을 'N원 받아요 / N원 보내요'로. 0이면 송금할 것이 없다(NT47). */
export function balanceText(balanceWon: number): { text: string; receives: boolean } {
  if (balanceWon > 0) return { text: `${formatWon(balanceWon)}원 받아요`, receives: true }
  if (balanceWon < 0) return { text: `${formatWon(-balanceWon)}원 보내요`, receives: false }
  return { text: '송금할 것이 없어요', receives: false }
}

/** 이름을 찾을 멤버 목록. 경비 응답의 `members`(나간 멤버 포함)를 그대로 넘긴다. */
export type SettlementPeople = readonly (Pick<
  components['schemas']['ExpenseMember'],
  'memberId' | 'name'
> & { left?: boolean })[]

/** 멤버 색 member-6(회색). 목록에 없는 멤버에 쓴다. */
const LEFT_COLOR_INDEX = 5

/**
 * 정산의 `memberId`를 이름, 멤버 색 번호, 나갔는지로. 색은 멤버 목록 순서로 정한다(MemberAvatar).
 * 나간 멤버도 목록에 있어 자기 색을 쓰고 이름 옆에 '나감'을 단다(S22, Figma 1304:6480).
 * 목록에 없으면 '나간 멤버'로 보인다(GLOSSARY).
 */
export function personOf(
  members: SettlementPeople,
  memberId: number,
): { name: string; colorIndex: number; left: boolean } {
  const index = members.findIndex((m) => m.memberId === memberId)
  if (index === -1) return { name: '나간 멤버', colorIndex: LEFT_COLOR_INDEX, left: false }
  const member = members[index]!
  return { name: member.name, colorIndex: index, left: member.left ?? false }
}
