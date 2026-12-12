import type { Meta, StoryObj } from '@storybook/vue3-vite'
import SettlementSummaryCard from './SettlementSummaryCard.vue'

const meta = {
  title: 'Components/SettlementSummaryCard',
  component: SettlementSummaryCard,
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof SettlementSummaryCard>

export default meta
type Story = StoryObj<typeof meta>

/** 경비 · 정산 접힘 1122:9361. 시온은 583,000원을 받는다. */
export const Receives: Story = { args: { name: '시온', balanceWon: 583000 } }

/** 보낼 돈이 있는 멤버. */
export const Sends: Story = { args: { name: '하람', balanceWon: -201000 } }

/** 경비 · 지출 없음 1122:9316. 모두 똑같이 냈을 때도 같다(NT47). */
export const NothingToSend: Story = { args: { name: '시온', balanceWon: 0 } }
