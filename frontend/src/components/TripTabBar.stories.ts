import type { Meta, StoryObj } from '@storybook/vue3-vite'
import TripTabBar from './TripTabBar.vue'

const meta = {
  title: 'Components/TripTabBar',
  component: TripTabBar,
  parameters: { layout: 'fullscreen' },
} satisfies Meta<typeof TripTabBar>

export default meta
type Story = StoryObj<typeof meta>

/** 지금 화면의 탭이 파랗다. Storybook 라우터는 / 에 있어 어느 탭도 켜지지 않는다. */
export const Default: Story = { args: { tripId: 42 } }
