import type { Meta, StoryObj } from '@storybook/vue3-vite'
import NameSendNoticeSheet from './NameSendNoticeSheet.vue'

const meta = {
  title: 'Organisms/NameSendNoticeSheet',
  component: NameSendNoticeSheet,
} satisfies Meta<typeof NameSendNoticeSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 짐 이름 전송 안내(Figma P0 · 01 1471:53678) */
export const Default: Story = {}

/** 고른 것을 저장하는 중: 두 버튼 잠김 */
export const Busy: Story = { args: { busy: true } }
