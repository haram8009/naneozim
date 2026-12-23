import type { Meta, StoryObj } from '@storybook/vue3-vite'
import DailyLimitSheet from './DailyLimitSheet.vue'

const meta = {
  title: 'Organisms/DailyLimitSheet',
  component: DailyLimitSheet,
} satisfies Meta<typeof DailyLimitSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 물품 분석 한도(Figma P0 · 04 1471:53931) */
export const Default: Story = {}
