import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import MemberCardsSection from './MemberCardsSection.vue'

const members = mockTripHome('tokyoTrip_42').members

const meta = {
  title: 'Organisms/MemberCardsSection',
  component: MemberCardsSection,
  args: { members, myMemberId: 1, tripId: 'tokyoTrip_42' },
  decorators: [() => ({ template: '<div class="w-87.5 p-2"><story /></div>' })],
} satisfies Meta<typeof MemberCardsSection>

export default meta
type Story = StoryObj<typeof meta>

/** 네 명 (Figma 1127:6068) */
export const Four: Story = {}

/** 한 명은 가방 막대 없음(항공편 없음·허용량 미입력) */
export const OneWithoutBag: Story = {
  args: { members: members.map((m, i) => (i === 3 ? { ...m, bagRemainingPercent: null } : m)) },
}

/** 방장 혼자: 카드 한 장 (Figma 홈 B2 475:10841) */
export const HostAlone: Story = { args: { members: members.slice(0, 1) } }
