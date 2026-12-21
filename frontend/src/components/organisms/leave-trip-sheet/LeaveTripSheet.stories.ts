import type { Meta, StoryObj } from '@storybook/vue3-vite'
import LeaveTripSheet from './LeaveTripSheet.vue'

const meta = {
  title: 'Organisms/LeaveTripSheet',
  component: LeaveTripSheet,
  args: { destination: '도쿄', itemCount: 1 },
} satisfies Meta<typeof LeaveTripSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 멤버가 나갈 때(Figma 방 나가기 확인 · 멤버 1304:6063) */
export const Member: Story = {}

/** 방장이 나갈 때: 다음 방장을 고른다(1304:6124) */
export const Host: Story = {
  args: {
    candidates: [
      { memberId: 2, name: '하람', colorIndex: 1 },
      { memberId: 3, name: '민지', colorIndex: 2 },
      { memberId: 4, name: '준호', colorIndex: 3 },
    ],
  },
}

/** 마지막 멤버: 방이 닫힌다(1304:6287) */
export const Last: Story = { args: { last: true, itemCount: 0 } }
