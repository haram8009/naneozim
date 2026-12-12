import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import { mockSettlement } from '@/mocks/settlement'
import SettlementDetails from './SettlementDetails.vue'

const members = mockTripHome(42).members

const meta = {
  title: 'Components/SettlementDetails',
  component: SettlementDetails,
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof SettlementDetails>

export default meta
type Story = StoryObj<typeof meta>

/** 경비 · 정산 접힘 1122:9361. 누르면 펼침 1114:15433처럼 멤버별 내역이 보인다. */
export const Default: Story = {
  args: { settlementMembers: mockSettlement.members, members },
}

/** 모두 똑같이 냈을 때(NT47). 멤버마다 '송금할 것이 없어요'. */
export const AllEven: Story = {
  args: {
    settlementMembers: members.map((member) => ({
      memberId: member.memberId,
      paidWon: 321000,
      owedWon: 321000,
      balanceWon: 0,
    })),
    members,
  },
}
