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

/** 누를 수 있는 상자. 이름은 짐 이름이다(S8). */
export const Toggle: Story = { args: { checked: false, label: '보조배터리 10000mAh' } }

export const ToggleChecked: Story = { args: { checked: true, label: '여권' } }
