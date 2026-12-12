import type { Meta, StoryObj } from '@storybook/vue3-vite'
import VisibilitySwitch from './VisibilitySwitch.vue'

const meta = {
  title: 'Components/VisibilitySwitch',
  component: VisibilitySwitch,
  decorators: [() => ({ template: '<div class="max-w-90 p-5"><story /></div>' })],
} satisfies Meta<typeof VisibilitySwitch>

export default meta
type Story = StoryObj<typeof meta>

/** 비공개(처음 값) */
export const Private: Story = { args: { modelValue: false } }

/** 공개 */
export const Visible: Story = { args: { modelValue: true } }
