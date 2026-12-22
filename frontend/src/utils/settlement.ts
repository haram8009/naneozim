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

/** 이름을 찾을 멤버 목록. 경비 응답의 `members`(나간 멤버 포함)를 그대로 넘긴다. 홈 멤버는 `left`가 없다. */
export type SettlementPeople = readonly (Pick<
  components['schemas']['ExpenseMember'],
  'memberId' | 'name'
> &
  Partial<Pick<components['schemas']['ExpenseMember'], 'left' | 'withdrawn'>>)[]

/** 멤버 색 member-6(회색). 나간 멤버와 목록에 없는 멤버에 쓴다. */
const LEFT_COLOR_INDEX = 5

/**
 * 정산의 `memberId`를 이름, 멤버 색 번호, '나감'을 달지(`left`), 탈퇴했는지로.
 * 색은 홈처럼 나가지 않은 멤버의 순서로 정해 화면마다 같은 사람이 같은 색이다(MemberAvatar).
 * 나간 멤버는 회색이고 이름 옆에 '나감'을 단다(S22). 목록에 없으면 '나간 멤버'로 보인다(GLOSSARY).
 * 탈퇴한 멤버는 이름이 이미 '탈퇴한 멤버'라 '나감'을 달지 않는다. 글자가 모두 '탈'이라 색으로 구분되게
 * 남은 멤버 다음 색을 차례로 쓴다(log 12/23 '탈퇴한 멤버의 색').
 */
export function personOf(
  members: SettlementPeople,
  memberId: number,
): { name: string; colorIndex: number; left: boolean; withdrawn: boolean } {
  const member = members.find((m) => m.memberId === memberId)
  if (!member) {
    return { name: '나간 멤버', colorIndex: LEFT_COLOR_INDEX, left: false, withdrawn: false }
  }
  const { name } = member
  const active = members.filter((m) => !m.left)
  if (member.withdrawn) {
    const colorIndex = active.length + members.filter((m) => m.withdrawn).indexOf(member)
    return { name, colorIndex, left: false, withdrawn: true }
  }
  if (member.left) return { name, colorIndex: LEFT_COLOR_INDEX, left: true, withdrawn: false }
  return { name, colorIndex: active.indexOf(member), left: false, withdrawn: false }
}
