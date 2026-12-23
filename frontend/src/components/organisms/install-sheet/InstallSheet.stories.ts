import type { Meta, StoryObj } from '@storybook/vue3-vite'
import InstallSheet from './InstallSheet.vue'

const meta = {
  title: 'Organisms/InstallSheet',
  component: InstallSheet,
  args: { tripId: 'tokyoTrip_42' },
} satisfies Meta<typeof InstallSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 홈 화면 추가 안내(1471:58025) */
export const Install: Story = {}

/** 카카오톡 외부 브라우저(1471:58186) */
export const Kakaotalk: Story = { args: { kakaotalk: true } }
