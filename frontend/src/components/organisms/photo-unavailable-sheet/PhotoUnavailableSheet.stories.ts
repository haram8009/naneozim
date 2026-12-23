import type { Meta, StoryObj } from '@storybook/vue3-vite'
import PhotoUnavailableSheet from './PhotoUnavailableSheet.vue'

const meta = {
  title: 'Organisms/PhotoUnavailableSheet',
  component: PhotoUnavailableSheet,
} satisfies Meta<typeof PhotoUnavailableSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 하루 횟수를 다 씀(Figma 1471:54024) */
export const Limit: Story = { args: { reason: 'limit' } }

/** 월 한도에 닿았거나 기능을 꺼 둠(Figma 1471:58583) */
export const Paused: Story = { args: { reason: 'paused' } }
