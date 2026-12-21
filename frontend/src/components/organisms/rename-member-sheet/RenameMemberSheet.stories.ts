import type { Meta, StoryObj } from '@storybook/vue3-vite'
import RenameMemberSheet from './RenameMemberSheet.vue'

const meta = {
  title: 'Organisms/RenameMemberSheet',
  component: RenameMemberSheet,
  args: { currentName: '하람', self: false, takenNames: ['시온', '민지', '준호'] },
} satisfies Meta<typeof RenameMemberSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 방장이 다른 멤버 이름을 고칠 때(Figma 이름 고치기 1304:5777) */
export const Other: Story = {}

/** 내 이름을 고칠 때(시안 members.html '방에서 쓸 내 이름') */
export const Self: Story = { args: { self: true } }

/** 이 방에서 이미 쓰는 이름(1304:5854). 칸에 '민지'를 넣으면 보인다 */
export const Duplicate: Story = { args: { currentName: '민지', takenNames: ['민지'] } }
