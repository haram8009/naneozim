import type { Meta, StoryObj } from '@storybook/vue3-vite'
import NeedsPurchaseField from './NeedsPurchaseField.vue'

const meta = {
  title: 'Organisms/NeedsPurchaseField',
  component: NeedsPurchaseField,
  args: { modelValue: false },
} satisfies Meta<typeof NeedsPurchaseField>

export default meta
type Story = StoryObj<typeof meta>

/** 이미 있어요 */
export const 이미있어요: Story = {}

/** 산 사람이 나간 경우(S22): 이름 옆에 '나감' */
export const 지출있음산사람나감: Story = {
  args: {
    modelValue: true,
    purchaseExpense: {
      expenseId: 9,
      payerName: '하람',
      payerLeft: true,
      payerWithdrawn: false,
      amountWon: 30000,
      canDelete: true,
    },
  },
}

/** 산 사람이 탈퇴한 경우(1447:9289): '님'과 '나감'을 붙이지 않는다 */
export const 지출있음산사람탈퇴: Story = {
  args: {
    modelValue: true,
    purchaseExpense: {
      expenseId: 9,
      payerName: '탈퇴한 멤버',
      payerLeft: true,
      payerWithdrawn: true,
      amountWon: 30000,
      canDelete: true,
    },
  },
}

/** 공용 짐 수정 · 지출 없음(1122:7344), 공용 짐 추가(1114:14377) */
export const 새로사야해요: Story = { args: { modelValue: true } }

/** 공용 짐 수정 · 지출 있음 · 등록자·방장(1122:7430) */
export const 지출있음등록자: Story = {
  args: {
    modelValue: true,
    purchaseExpense: {
      expenseId: 9,
      payerName: '시온',
      payerLeft: false,
      payerWithdrawn: false,
      amountWon: 30000,
      canDelete: true,
    },
    expenseTo: { name: 'expenses', params: { tripId: 'tokyoTrip_42' }, query: { expense: 9 } },
  },
}

/** 공용 짐 수정 · 지출 있음 · 다른 멤버(1122:7517) */
export const 지출있음다른멤버: Story = {
  args: {
    modelValue: true,
    purchaseExpense: {
      expenseId: 9,
      payerName: '시온',
      payerLeft: false,
      payerWithdrawn: false,
      amountWon: 30000,
      canDelete: false,
    },
  },
}

/** 공용 짐 수정 · 지출 없음(1122:7344): 구매 지출이 없으면 '샀어요, 금액 입력하기 ›' */
export const 샀어요링크: Story = { args: { modelValue: true, purchasable: true } }

/** 이미 있어요여도 구매 지출이 없으면 링크만 보인다(log 12/13 '샀어요 링크') */
export const 샀어요링크이미있어요: Story = { args: { modelValue: false, purchasable: true } }
