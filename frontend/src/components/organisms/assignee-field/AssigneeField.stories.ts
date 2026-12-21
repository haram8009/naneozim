import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import { assigneeOptions } from '@/utils/assignee'
import AssigneeField from './AssigneeField.vue'

const home = mockTripHome('tokyoTrip_42')
const options = assigneeOptions(home.members, home.sharedItems, home.me.memberId, null)

const meta = {
  title: 'Organisms/AssigneeField',
  component: AssigneeField,
  args: { options, modelValue: null },
} satisfies Meta<typeof AssigneeField>

export default meta
type Story = StoryObj<typeof meta>

/** 공용 짐 추가를 처음 열 때: 아직 미정 (log 12/11 '공용 짐 추가 · 처음 고른 담당자') */
export const Unassigned: Story = {}

/** 공용 짐 수정: 지금 담당자를 고른 채 (Figma 1122:7344) */
export const Assigned: Story = { args: { modelValue: 1 } }
