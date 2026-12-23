import type { Meta, StoryObj } from '@storybook/vue3-vite'
import type { components } from '@/api/schema'
import MemberCard from './MemberCard.vue'

type HomeMember = components['schemas']['HomeMember']

const base: HomeMember = {
  memberId: 1,
  name: '시온',
  isHost: true,
  progress: { checkedCount: 5, totalCount: 9 },
  hasUncheckedRequired: true,
  confirmed: false,
  bagRemainingPercent: 74,
}

const meta = {
  title: 'Organisms/MemberCard',
  component: MemberCard,
  args: { member: base, colorIndex: 0, isMe: true, tripId: 'tokyoTrip_42' },
  decorators: [() => ({ template: '<div class="w-42.5 p-2"><story /></div>' })],
} satisfies Meta<typeof MemberCard>

export default meta
type Story = StoryObj<typeof meta>

/** 시온 (나): 확정 전, 알림 뱃지, 가방 74% (Figma 1127:6073) */
export const Me: Story = {}

/** 민지: 확정함, 뱃지 없음 */
export const Confirmed: Story = {
  args: {
    member: {
      ...base,
      memberId: 3,
      name: '민지',
      progress: { checkedCount: 7, totalCount: 9 },
      hasUncheckedRequired: false,
      confirmed: true,
      bagRemainingPercent: 59,
    },
    colorIndex: 2,
    isMe: false,
  },
}

/** 항공편 없음·허용량 미입력: 가방 여유 미표시 (NT60·NT61) */
export const NoBag: Story = {
  args: { member: { ...base, bagRemainingPercent: null }, isMe: false },
}

/** 가방이 넘침: 0% 남음 (NT59) */
export const BagFull: Story = {
  args: { member: { ...base, bagRemainingPercent: 0 }, isMe: false },
}

/** 긴 이름과 두 자리 체크 수: 이름만 줄이고 (나)를 남기며, 준비 줄은 넘치지 않고 꺾인다 */
export const LongText: Story = {
  args: {
    member: {
      ...base,
      name: '아주긴이름을쓰는멤버',
      progress: { checkedCount: 10, totalCount: 10 },
    },
  },
}

/** 하람: 새 방장(Figma 여행방 홈 · 새 방장 1304:6364) */
export const NewHost: Story = {
  args: {
    member: { ...base, memberId: 2, name: '하람', hasUncheckedRequired: false },
    colorIndex: 1,
    isMe: false,
    newHost: true,
  },
}

/** 내가 새 방장: 360px 폭 카드에서는 '새 방장'이 이름 아래로 내려간다. */
export const NewHostMe: Story = {
  args: {
    member: { ...base, memberId: 2, name: '하람', hasUncheckedRequired: true },
    colorIndex: 1,
    isMe: true,
    newHost: true,
  },
}
