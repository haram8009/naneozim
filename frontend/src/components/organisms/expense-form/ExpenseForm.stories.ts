import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import type { ExpenseDraft } from '@/utils/expense'
import ExpenseForm from './ExpenseForm.vue'

const members = [
  { memberId: 1, name: '시온' },
  { memberId: 2, name: '하람' },
  { memberId: 3, name: '민지' },
  { memberId: 4, name: '준호' },
]

const meta = {
  title: 'Organisms/ExpenseForm',
  component: ExpenseForm,
} satisfies Meta<typeof ExpenseForm>

export default meta
type Story = StoryObj<typeof meta>

function story(draft: ExpenseDraft, readonly = false, fixedTitle?: string): Story {
  return {
    args: { members, readonly, fixedTitle, modelValue: draft },
    render: (args) => ({
      components: { ExpenseForm },
      setup: () => ({ args, draft: ref(args.modelValue) }),
      template:
        '<div class="p-5"><ExpenseForm v-model="draft" :members="args.members" :readonly="args.readonly" :fixed-title="args.fixedTitle" /></div>',
    }),
  }
}

/** 지출 추가 · 입력 전(Figma 1122:9707) */
export const Empty = story({
  amountWon: null,
  title: '',
  payerMemberId: 1,
  shareMemberIds: [1, 2, 3, 4],
})

/** 지출 추가 · 남는 원 있음(Figma 1114:15739) */
export const Remainder = story({
  amountWon: 100000,
  title: '저녁 식사',
  payerMemberId: 1,
  shareMemberIds: [1, 2, 4],
})

/** 지출 추가 · 금액 오류(Figma 1122:9632) */
export const AmountError = story({
  amountWon: 0,
  title: '편의점 간식',
  payerMemberId: 1,
  shareMemberIds: [1, 2, 3, 4],
})

/** 지출 상세 · 읽기 전용(Figma 1122:9954) */
export const Readonly = story(
  { amountWon: 30000, title: '전기포트', payerMemberId: 1, shareMemberIds: [1, 2, 3, 4] },
  true,
)

/** 구매 금액 입력(Figma 1122:9483): 항목 칸 '무엇을 샀나요?'가 고정·비활성 */
export const FixedTitle = story(
  { amountWon: 30000, title: '전기포트', payerMemberId: 1, shareMemberIds: [1, 2, 3, 4] },
  false,
  '전기포트 (공용 짐)',
)
