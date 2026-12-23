import type { Meta, StoryObj } from '@storybook/vue3-vite'
import TripOffline from './TripOffline.vue'

const meta = {
  title: 'Organisms/TripOffline',
  component: TripOffline,
} satisfies Meta<typeof TripOffline>

export default meta
type Story = StoryObj<typeof meta>

/** 오프라인 복귀(1471:58269) */
export const Default: Story = {}
