import type { Meta, StoryObj } from '@storybook/vue3-vite'
import AnalysisLimitSheet from './AnalysisLimitSheet.vue'

const meta = {
  title: 'Organisms/AnalysisLimitSheet',
  component: AnalysisLimitSheet,
} satisfies Meta<typeof AnalysisLimitSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 하루 횟수를 다 씀(Figma 1471:53931) */
export const Default: Story = {}

/** 사진 확인 하루 횟수를 다 씀(S30 #569). 사진용 프레임은 없다. */
export const Photo: Story = { args: { channel: 'PHOTO' } }
