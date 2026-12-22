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

/** 탈퇴한 멤버(1441:8888). 두 사람 모두 탈퇴해 한 줄에 넘치면 금액이 아래 줄로 간다(1441:9126). */
export const WithdrawnMembers: Story = {
  args: {
    transfers: [
      { fromMemberId: 2, toMemberId: 1, amountWon: 201000 },
      { fromMemberId: 2, toMemberId: 3, amountWon: 201000 },
    ],
    members: [
      { memberId: 1, name: '시온', left: false, withdrawn: false },
      { memberId: 2, name: '탈퇴한 멤버 1', left: true, withdrawn: true },
      { memberId: 3, name: '탈퇴한 멤버 2', left: true, withdrawn: true },
    ],
  },
}
