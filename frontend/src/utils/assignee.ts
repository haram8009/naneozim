import type { components } from '@/api/schema'

type HomeMember = components['schemas']['HomeMember']
type Item = components['schemas']['ItemResponse']

/** 담당자 고르기의 한 줄(Figma Assignee option). `memberId`가 null이면 '아직 미정'. */
export interface AssigneeOption {
  memberId: number | null
  label: string
  hint: string
  /** 아바타 색. 멤버 목록 순서(MemberAvatar). 아직 미정은 null. */
  colorIndex: number | null
  /** 아바타 글자에 쓰는 이름. '(나)'를 붙이지 않는다. */
  name: string
}

/**
 * 담당자 선택 시트와 공용 짐 추가·수정의 '누가 가져갈까요?' 줄(log 12/06 '담당자 선택').
 * 멤버마다 가져갈 공용 짐 수를 보인다(log '담당자 선택·공용 짐 추가의 kg'). 공용 짐은 모두에게 보이므로
 * 홈의 `sharedItems`로 센다.
 */
export function assigneeOptions(
  members: HomeMember[],
  sharedItems: Item[],
  myMemberId: number,
  currentId: number | null,
): AssigneeOption[] {
  const unassigned: AssigneeOption = {
    memberId: null,
    label: '아직 미정',
    hint: '가져갈 사람 없이 둬요',
    colorIndex: null,
    name: '',
  }
  return [
    unassigned,
    ...members.map(({ memberId, name }, colorIndex) => {
      const count = sharedItems.filter((item) => item.assigneeMemberId === memberId).length
      return {
        memberId,
        label: memberId === myMemberId ? `${name} (나)` : name,
        hint:
          memberId === currentId
            ? `지금 가져가는 사람 · 공용 짐 ${count}개`
            : `가져갈 공용 짐 ${count}개`,
        colorIndex,
        name,
      }
    }),
  ]
}

/** '담당을 비울까요?' 시트 본문(Figma 1127:6823, log 12/11 '내 담당 비우기 문구'). */
export function clearAssigneeBody(name: string, isMe: boolean): string {
  return `${isMe ? '내' : `${name} 님`} 짐에서 빠지고 가져갈 사람이 없는 짐이 돼요.`
}
