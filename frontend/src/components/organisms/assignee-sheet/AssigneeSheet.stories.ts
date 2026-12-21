import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import { assigneeOptions } from '@/utils/assignee'
import AssigneeSheet from './AssigneeSheet.vue'

const home = mockTripHome('tokyoTrip_42')

const meta = {
  title: 'Organisms/AssigneeSheet',
  component: AssigneeSheet,
  args: {
    itemName: '헤어드라이어',
    sub: '위탁',
    options: assigneeOptions(home.members, home.sharedItems, home.me.memberId, 2),
    currentId: 2,
  },
} satisfies Meta<typeof AssigneeSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 지금 가져가는 사람이 골라진 채 열림 (Figma 1127:6500의 줄 모양) */
export const Assigned: Story = {}

/** 가져갈 사람이 없는 짐: 아직 미정이 골라진 채 열림 */
export const Unassigned: Story = {
  args: {
    itemName: '멀티탭',
    sub: '기내',
    options: assigneeOptions(home.members, home.sharedItems, home.me.memberId, null),
    currentId: null,
  },
}
