import type { Meta, StoryObj } from '@storybook/vue3-vite'
import TripMenuSheet from './TripMenuSheet.vue'

const meta = {
  title: 'Organisms/TripMenuSheet',
  component: TripMenuSheet,
  parameters: { layout: 'fullscreen' },
  args: { tripId: 'tokyoTrip_42' },
} satisfies Meta<typeof TripMenuSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 방장과 멤버가 같다(1471:57762) */
export const Default: Story = {}
