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

/** 첫 방문에서 카카오톡으로 연 경우에는 사이트 주소를 복사한다. */
export const KakaotalkIntro: Story = { args: { tripId: undefined, kakaotalk: true } }
