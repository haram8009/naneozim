import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { ref } from 'vue'
import type { ExpenseDraft } from '@/utils/expense'
import ExpenseForm from '../ExpenseForm.vue'

const members = [
  { memberId: 1, name: '시온' },
  { memberId: 2, name: '하람' },
  { memberId: 3, name: '민지' },
  { memberId: 4, name: '준호' },
]

function mountForm(draft: ExpenseDraft, readonly = false) {
  const model = ref(draft)
  const wrapper = mount(ExpenseForm, {
    props: {
      members,
      readonly,
      modelValue: model.value,
      'onUpdate:modelValue': (value: ExpenseDraft) => {
        model.value = value
        void wrapper.setProps({ modelValue: value })
      },
    },
  })
  return { wrapper, model }
}

const empty: ExpenseDraft = {
  amountWon: null,
  title: '',
  payerMemberId: 1,
  shareMemberIds: [1, 2, 3, 4],
}

function amountInput(wrapper: ReturnType<typeof mount>) {
  return wrapper.get('input[inputmode="numeric"]')
}

describe('ExpenseForm', () => {
  it('입력 전에는 금액 오류 없이 4명 전원이다', () => {
    const { wrapper } = mountForm(empty)
    expect(wrapper.text()).toContain('나눌 사람 · 4명 전원')
    expect(wrapper.text()).not.toContain('1원부터 1억 원까지 입력해 주세요')
    expect(amountInput(wrapper).attributes('placeholder')).toBe('0')
  })

  it('금액을 넣으면 쉼표를 찍고 1명당 금액과 남는 원을 보인다', async () => {
    const { wrapper, model } = mountForm({ ...empty, shareMemberIds: [1, 2, 4] })
    await amountInput(wrapper).setValue('100000')
    expect(model.value.amountWon).toBe(100000)
    expect((amountInput(wrapper).element as HTMLInputElement).value).toBe('100,000')
    expect(wrapper.text()).toContain('나눌 사람 · 3명, 1명당 33,333원 (남는 1원은 시온)')
  })

  it('NT40 0원을 넣으면 금액 아래에 오류를 보인다', async () => {
    const { wrapper } = mountForm(empty)
    await amountInput(wrapper).setValue('0')
    expect(wrapper.text()).toContain('1원부터 1억 원까지 입력해 주세요')
    expect(amountInput(wrapper).attributes('aria-invalid')).toBe('true')
  })

  it('NT40 음수와 소수는 받지 않고 이전 금액을 그대로 둔다', async () => {
    const { wrapper, model } = mountForm({ ...empty, amountWon: 30000 })
    await amountInput(wrapper).setValue('-1.5')
    expect(model.value.amountWon).toBe(30000)
    expect((amountInput(wrapper).element as HTMLInputElement).value).toBe('30,000')
  })

  it('금액을 지우면 비운 값으로 돌아간다', async () => {
    const { wrapper, model } = mountForm({ ...empty, amountWon: 30000 })
    await amountInput(wrapper).setValue('')
    expect(model.value.amountWon).toBeNull()
    expect(wrapper.text()).not.toContain('1원부터 1억 원까지 입력해 주세요')
  })

  it('항목을 쓰면 받은 값을 고치지 않고 새 값으로 알린다', async () => {
    const draft = { ...empty }
    const { wrapper, model } = mountForm(draft)
    await wrapper.get('input[maxlength="20"]').setValue('저녁 식사')
    expect(model.value.title).toBe('저녁 식사')
    expect(draft.title).toBe('')
  })

  it('결제자를 바꾸면 남는 원을 부담하는 사람도 바뀐다', async () => {
    const { wrapper } = mountForm({ ...empty, amountWon: 100000, shareMemberIds: [1, 2, 4] })
    const payer = wrapper.findAll('fieldset')[0]!
    await payer.findAll('input')[1]!.setValue(true)
    expect(wrapper.text()).toContain('(남는 1원은 하람)')
  })

  it('읽기 전용이면 칸을 바꿀 수 없고 누르면 blocked를 알린다', async () => {
    const { wrapper } = mountForm(
      { amountWon: 30000, title: '전기포트', payerMemberId: 1, shareMemberIds: [1, 2, 3, 4] },
      true,
    )
    expect(amountInput(wrapper).attributes('readonly')).toBeDefined()
    expect(wrapper.get('input[maxlength="20"]').attributes('readonly')).toBeDefined()
    await amountInput(wrapper).trigger('click')
    expect(wrapper.emitted('blocked')).toHaveLength(1)
    expect(wrapper.text()).toContain('나눌 사람 · 4명, 1명당 7,500원')
  })
})
