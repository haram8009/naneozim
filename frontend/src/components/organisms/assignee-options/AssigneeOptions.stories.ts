import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import { assigneeOptions } from '@/utils/assignee'
import AssigneeOptions from './AssigneeOptions.vue'

const home = mockTripHome('tokyoTrip_42')

const meta = {
  title: 'Organisms/AssigneeOptions',
  component: AssigneeOptions,
  args: {
    options: assigneeOptions(home.members, home.sharedItems, home.me.memberId, null),
    labelledby: 'assignee-title',
    modelValue: null,
  },
  decorators: [
    () => ({
      template:
        '<div class="max-w-90 p-5"><p id="assignee-title" class="text-16 font-bold">누가 가져갈까요?</p><story /></div>',
    }),
  ],
} satisfies Meta<typeof AssigneeOptions>

export default meta
type Story = StoryObj<typeof meta>

/** 아직 미정 고름 */
export const Unassigned: Story = {}

/** 지금 가져가는 사람(하람)을 고름 */
export const Current: Story = {
  args: {
    options: assigneeOptions(home.members, home.sharedItems, home.me.memberId, 2),
    modelValue: 2,
  },
}
