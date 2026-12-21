import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import ExpenseAddSheet from './ExpenseAddSheet.vue'

const home = mockTripHome('tokyoTrip_42')

const meta = {
  title: 'Organisms/ExpenseAddSheet',
  component: ExpenseAddSheet,
  args: { members: home.members, payerMemberId: home.me.memberId },
} satisfies Meta<typeof ExpenseAddSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 지출 추가 · 입력 전(Figma 1122:9707). 내가 결제자, 전원이 나눌 사람이고 등록은 막혀 있다 */
export const Empty: Story = {}

/** 보내는 중: 등록을 잠근다 */
export const Busy: Story = { args: { busy: true } }

/** 구매 금액 입력(Figma 1122:9483): 제목과 항목 칸이 고정된다 */
export const Purchase: Story = { args: { itemName: '전기포트' } }
