import type { Meta, StoryObj } from '@storybook/vue3-vite'
import PackCheckBox from './PackCheckBox.vue'

const meta = {
  title: 'Components/PackCheckBox',
  component: PackCheckBox,
} satisfies Meta<typeof PackCheckBox>

export default meta
type Story = StoryObj<typeof meta>

export const Unchecked: Story = { args: { checked: false } }

export const Checked: Story = { args: { checked: true } }
