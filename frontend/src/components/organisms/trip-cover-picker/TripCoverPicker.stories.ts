import type { Meta, StoryObj } from '@storybook/vue3-vite'
import TripCoverPicker from './TripCoverPicker.vue'

const meta = {
  title: 'Organisms/TripCoverPicker',
  component: TripCoverPicker,
  decorators: [() => ({ template: '<div class="max-w-90 p-5"><story /></div>' })],
} satisfies Meta<typeof TripCoverPicker>

export default meta
type Story = StoryObj<typeof meta>

export const Empty: Story = {}
export const Selected: Story = { args: { modelValue: 5 } }
export const Saving: Story = { args: { modelValue: 5, disabled: true } }
