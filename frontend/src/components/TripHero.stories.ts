import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import TripHero from './TripHero.vue'

const { trip } = mockTripHome(42)

const meta = {
  title: 'Components/TripHero',
  component: TripHero,
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof TripHero>

export default meta
type Story = StoryObj<typeof meta>

export const Default: Story = { args: { trip, memberCount: 4 } }

/** 달이 바뀌는 여행 */
export const AcrossMonths: Story = {
  args: {
    trip: { ...trip, startDate: '2026-12-30', endDate: '2027-01-02', dDay: 20 },
    memberCount: 2,
  },
}
