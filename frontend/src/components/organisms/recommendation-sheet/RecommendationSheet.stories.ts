import type { Meta, StoryObj } from '@storybook/vue3-vite'
import RecommendationSheet from './RecommendationSheet.vue'

const item = {
  itemId: 1,
  name: '우산',
  quantity: 1,
  weightG: 300,
  location: 'CABIN',
  tripCount: 3,
} as const
const meta = {
  component: RecommendationSheet,
  args: { items: [item], busy: false },
} satisfies Meta<typeof RecommendationSheet>
export default meta
type Story = StoryObj<typeof meta>
export const Single: Story = {}
export const Multiple: Story = { args: { items: [item, { ...item, itemId: 2, name: '수영복' }] } }
