import type { Meta, StoryObj } from '@storybook/vue3-vite'
import EntrySplash from './EntrySplash.vue'

const meta = {
  title: 'Components/EntrySplash',
  component: EntrySplash,
  parameters: { layout: 'fullscreen' },
} satisfies Meta<typeof EntrySplash>

export default meta
type Story = StoryObj<typeof meta>

/** 사이트 입구에서 첫 화면을 고르는 동안. */
export const Default: Story = {}
