import type { Meta, StoryObj } from '@storybook/vue3-vite'
import AnalysisNoticeSheet from './AnalysisNoticeSheet.vue'

const meta = {
  title: 'Organisms/AnalysisNoticeSheet',
  component: AnalysisNoticeSheet,
} satisfies Meta<typeof AnalysisNoticeSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 처음 분석하기 전(Figma 1471:53678) */
export const Default: Story = {}

/** 사진을 처음 보내기 전(Figma 1471:53777) */
export const Photo: Story = { args: { channel: 'PHOTO' } }

/** 선택을 저장하는 동안 */
export const Busy: Story = { args: { busy: true } }
