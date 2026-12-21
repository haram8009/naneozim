import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import { mockSettlement } from '@/mocks/settlement'
import SettlementDetails from './SettlementDetails.vue'

const members = mockTripHome('tokyoTrip_42').members

const meta = {
  title: 'Organisms/SettlementDetails',
  component: SettlementDetails,
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof SettlementDetails>

export default meta
type Story = StoryObj<typeof meta>

/** 경비 · 정산 접힘 1122:9361. 누르면 펼침 1114:15433처럼 멤버별 내역이 보인다. */
export const Default: Story = {
  args: { settlementMembers: mockSettlement.members, members },
}

/** 경비 · 정산 펼침 1114:15433. 토글을 눌러 펼친 모습이다. */
export const Expanded: Story = {
  args: Default.args,
  play: async ({ canvas, userEvent }) => {
    await userEvent.click(canvas.getByRole('button', { name: '정산 자세히 보기' }))
  },
}
