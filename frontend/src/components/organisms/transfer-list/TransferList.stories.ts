import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import { mockSettlement } from '@/mocks/settlement'
import TransferList from './TransferList.vue'

const members = mockTripHome('tokyoTrip_42').members

const meta = {
  title: 'Organisms/TransferList',
  component: TransferList,
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof TransferList>

export default meta
type Story = StoryObj<typeof meta>

/** 경비 · 정산 펼침 1114:15433의 송금 목록. */
export const Default: Story = { args: { transfers: mockSettlement.transfers, members } }

/** 송금이 없으면(지출 없음, 모두 똑같이 냄) 아무것도 그리지 않는다. */
export const Empty: Story = { args: { transfers: [], members } }

export const LeftMembers: Story = {
  args: {
    transfers: [{ fromMemberId: 1, toMemberId: 2, amountWon: 321000 }],
    members: members.map((m) => ({ ...m, left: true })),
  },
}
