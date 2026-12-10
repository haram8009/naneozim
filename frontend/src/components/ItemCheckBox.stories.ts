import type { Meta, StoryObj } from '@storybook/vue3-vite'
import ItemCheckBox from './ItemCheckBox.vue'

const meta = {
  title: 'Components/ItemCheckBox',
  component: ItemCheckBox,
} satisfies Meta<typeof ItemCheckBox>

export default meta
type Story = StoryObj<typeof meta>

export const Unchecked: Story = { args: { checked: false } }

export const Checked: Story = { args: { checked: true } }
