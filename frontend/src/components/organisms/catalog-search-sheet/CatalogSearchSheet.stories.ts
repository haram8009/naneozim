import type { Meta, StoryObj } from '@storybook/vue3-vite'
import CatalogSearchSheet from './CatalogSearchSheet.vue'

const meta = {
  title: 'Organisms/CatalogSearchSheet',
  component: CatalogSearchSheet,
  args: { name: '여행용 충전기' },
} satisfies Meta<typeof CatalogSearchSheet>

export default meta
type Story = StoryObj<typeof meta>
export const Default: Story = {}
export const KeepsDetail: Story = { args: { name: '배터리 10000mAh', chosenId: 2301 } }
