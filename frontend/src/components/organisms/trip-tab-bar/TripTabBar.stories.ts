import type { Decorator, Meta, StoryObj } from '@storybook/vue3-vite'
import { useRouter } from 'vue-router'
import TripTabBar from './TripTabBar.vue'

/** Storybook 라우터를 그 탭의 주소로 옮겨 켜진 탭을 보여 준다. */
function at(path: string): Decorator {
  return () => ({
    setup() {
      void useRouter().replace(path)
    },
    template: '<story />',
  })
}

const meta = {
  title: 'Organisms/TripTabBar',
  component: TripTabBar,
  args: { tripId: 'tokyoTrip_42' },
} satisfies Meta<typeof TripTabBar>

export default meta
type Story = StoryObj<typeof meta>

export const Home: Story = { decorators: [at('/trips/tokyoTrip_42')] }
export const MyItems: Story = { decorators: [at('/trips/tokyoTrip_42/my-items')] }
export const Expenses: Story = { decorators: [at('/trips/tokyoTrip_42/expenses')] }
export const MyInfo: Story = { decorators: [at('/trips/tokyoTrip_42/my-info')] }
