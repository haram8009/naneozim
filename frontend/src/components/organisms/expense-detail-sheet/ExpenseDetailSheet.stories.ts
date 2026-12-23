import type { Meta, StoryObj } from '@storybook/vue3-vite'
import type { components } from '@/api/schema'
import { mockTripHome } from '@/mocks/handlers'
import ExpenseDetailSheet from './ExpenseDetailSheet.vue'

const home = mockTripHome('tokyoTrip_42')

/** Figma 지출 상세의 예시. 시온이 낸 전기포트 30,000원을 넷이 나눈다. */
const expense = {
  id: 1,
  title: '전기포트',
  amountWon: 30000,
  payerMemberId: 1,
  shareMemberIds: [1, 2, 3, 4],
  itemId: null,
  itemName: null,
  registeredByMemberId: 1,
  canEdit: true,
  version: 0,
} satisfies components['schemas']['ExpenseResponse']

const meta = {
  title: 'Organisms/ExpenseDetailSheet',
  component: ExpenseDetailSheet,
  args: { members: home.members.map((m) => ({ ...m, left: false, withdrawn: false })), expense },
} satisfies Meta<typeof ExpenseDetailSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 지출 상세(Figma 1122:9880). 고치기 전에는 '지출 삭제'만 있다. 칸을 고치면 '저장'이 옆에 생긴다(1122:9802) */
export const Editable: Story = {}

/** 읽기 전용(Figma 1122:9954). 결제자는 고른 사람만, 버튼 대신 등록한 사람을 알린다 */
export const ReadOnly: Story = { args: { expense: { ...expense, canEdit: false } } }

const notice = '다른 사람이 먼저 수정했어요. 최신 내용으로 바꿨으니 확인하고 다시 저장해 주세요.'

/** 동시 수정 충돌(Figma 1122:10012). 최신 값으로 다시 채우고 폼 위에 빨간 안내를 둔다 */
export const Conflict: Story = {
  args: { expense: { ...expense, amountWon: 32000, version: 1 }, notice },
}

/** 보내는 중: 두 버튼을 잠근다 */
export const Busy: Story = {
  args: { busy: true, notice },
}

/** 나간 준호가 낸 지출을 방장이 고친다. 준호를 남긴 채 다른 사람을 넣고 뺄 수 있고, 준호는 뺄 수만 있다(S22, log 12/21) */
export const LeftMemberEditable: Story = {
  args: {
    members: home.members.map((m) => ({ ...m, left: m.memberId === 4, withdrawn: false })),
    expense: { ...expense, payerMemberId: 4, shareMemberIds: [1, 2, 4] },
  },
}

export const LeftMember: Story = {
  args: {
    members: home.members.map((m) => ({ ...m, left: m.memberId === 1, withdrawn: false })),
    expense: { ...expense, canEdit: false },
  },
}
