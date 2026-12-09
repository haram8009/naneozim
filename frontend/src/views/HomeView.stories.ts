import type { Meta, StoryObj } from '@storybook/vue3-vite'
import HomeView from './HomeView.vue'

const meta = {
  title: 'Pages/Home',
  component: HomeView,
} satisfies Meta<typeof HomeView>

export default meta
type Story = StoryObj<typeof meta>

export const Default: Story = {}
