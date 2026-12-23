import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import MemberManageSection from './MemberManageSection.vue'

const home = mockTripHome('tokyoTrip_42')
const reload = () => Promise.resolve()

const meta = {
  title: 'Organisms/MemberManageSection',
  component: MemberManageSection,
} satisfies Meta<typeof MemberManageSection>

export default meta
type Story = StoryObj<typeof meta>

/** 방장. 모든 멤버 줄을 누를 수 있고 방장 넘기기가 있다 */
export const Host: Story = { args: { home, reload } }

/** 멤버. 내 줄만 누를 수 있다 */
export const Member: Story = {
  args: { home: { ...home, me: { memberId: 2, isHost: false } }, reload },
}

/** 혼자 남은 방장. 넘길 사람이 없다 */
export const Alone: Story = {
  args: { home: { ...home, members: home.members.slice(0, 1) }, reload },
}
