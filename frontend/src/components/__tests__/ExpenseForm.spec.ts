import { afterEach, describe, expect, it } from 'vitest'
import { nextTick, ref } from 'vue'
import { mount, type VueWrapper } from '@vue/test-utils'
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
    attachTo: document.body,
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

/** 라벨 글자로 찾은 입력칸. */
function field(wrapper: VueWrapper, label: string) {
  const found = wrapper.findAll('label').find((l) => l.text() === label)
  if (!found) throw new Error(`'${label}' 칸이 없어요`)
  return wrapper.get<HTMLInputElement>(`[id="${found.attributes('for')}"]`)
}

const amount = (wrapper: VueWrapper) => field(wrapper, '금액')
const title = (wrapper: VueWrapper) => field(wrapper, '어디에 썼나요?')

/** 제목이 legend로 시작하는 칩 줄에서 이름표로 찾은 칩. */
function chip(wrapper: VueWrapper, legend: string, name: string) {
  const group = wrapper.findAll('fieldset').find((f) => f.get('legend').text().startsWith(legend))
  const label = group?.findAll('label').find((l) => l.text() === name)
  if (!label) throw new Error(`'${legend}'의 '${name}' 칩이 없어요`)
  return label.get<HTMLInputElement>('input')
}

/** 브라우저처럼 칸의 글자와 커서를 바꾸고 input을 보낸다. */
async function edit(wrapper: VueWrapper, text: string, caret: number, inputType: string) {
  const input = amount(wrapper).element
  input.focus()
  input.value = text
  input.setSelectionRange(caret, caret)
  input.dispatchEvent(new InputEvent('input', { inputType, bubbles: true }))
  await nextTick()
  return input
}

afterEach(() => {
  document.body.innerHTML = ''
})

describe('ExpenseForm', () => {
  it('입력 전에는 금액 오류 없이 4명 전원이다', () => {
    const { wrapper } = mountForm(empty)
    expect(wrapper.text()).toContain('나눌 사람 · 4명 전원')
    expect(wrapper.text()).not.toContain('1원부터 1억 원까지 입력해 주세요')
    expect(amount(wrapper).attributes('placeholder')).toBe('0')
  })

  it('금액을 넣으면 쉼표를 찍고 1명당 금액과 남는 원을 보인다', async () => {
    const { wrapper, model } = mountForm({ ...empty, shareMemberIds: [1, 2, 4] })
    await amount(wrapper).setValue('100000')
    expect(model.value.amountWon).toBe(100000)
    expect(amount(wrapper).element.value).toBe('100,000')
    expect(wrapper.text()).toContain('나눌 사람 · 3명, 1명당 33,333원 (남는 1원은 시온)')
  })

  it('NT40 0원을 넣으면 금액 아래에 오류를 보이고 낭독기에 알린다', async () => {
    const { wrapper } = mountForm(empty)
    await amount(wrapper).setValue('0')
    const error = wrapper.get('[aria-live="polite"]')
    expect(error.text()).toBe('1원부터 1억 원까지 입력해 주세요')
    expect(amount(wrapper).attributes('aria-invalid')).toBe('true')
  })

  it('금액 칸은 단위 원과 오류를 칸의 설명으로 읽는다', async () => {
    const { wrapper } = mountForm(empty)
    const described = () =>
      (amount(wrapper).attributes('aria-describedby') ?? '')
        .split(' ')
        .map((id) => document.getElementById(id)?.textContent)
    expect(described()).toEqual(['원'])
    await amount(wrapper).setValue('0')
    expect(described()).toEqual(['원', '1원부터 1억 원까지 입력해 주세요'])
  })

  it('NT40 음수와 소수는 받지 않고 이전 금액을 그대로 둔다', async () => {
    const { wrapper, model } = mountForm({ ...empty, amountWon: 30000 })
    await amount(wrapper).setValue('-1.5')
    expect(model.value.amountWon).toBe(30000)
    expect(amount(wrapper).element.value).toBe('30,000')
  })

  it('금액 밑줄의 빈 곳을 눌러도 금액 칸으로 간다', () => {
    const { wrapper } = mountForm(empty)
    // '원' 옆 빈 곳은 단위와 칸을 담은 밑줄 줄 자체다.
    const unit = wrapper.findAll('span').find((s) => s.text() === '원')!
    unit.element.parentElement!.dispatchEvent(new MouseEvent('click'))
    expect(document.activeElement).toBe(amount(wrapper).element)
  })

  it('금액을 지우면 비운 값으로 돌아간다', async () => {
    const { wrapper, model } = mountForm({ ...empty, amountWon: 30000 })
    await amount(wrapper).setValue('')
    expect(model.value.amountWon).toBeNull()
    expect(wrapper.text()).not.toContain('1원부터 1억 원까지 입력해 주세요')
  })

  it('가운데 숫자를 고쳐도 커서는 고친 숫자 뒤에 남는다', async () => {
    const { wrapper, model } = mountForm({ ...empty, amountWon: 30000 })
    // '30,000'의 3 뒤에 5를 넣었다.
    const input = await edit(wrapper, '350,000', 2, 'insertText')
    expect(model.value.amountWon).toBe(350000)
    expect(input.value).toBe('350,000')
    expect(input.selectionStart).toBe(2)
  })

  it('쉼표 바로 뒤에서 지우면 쉼표 앞 숫자를 지운다', async () => {
    const { wrapper, model } = mountForm({ ...empty, amountWon: 30000 })
    // '30,000'의 쉼표 뒤(3번째)에서 지우기를 눌러 쉼표만 빠졌다.
    const input = await edit(wrapper, '30000', 2, 'deleteContentBackward')
    expect(model.value.amountWon).toBe(3000)
    expect(input.value).toBe('3,000')
    expect(input.selectionStart).toBe(1)
  })

  it('항목을 쓰면 받은 값을 고치지 않고 새 값으로 알린다', async () => {
    const draft = { ...empty }
    const { wrapper, model } = mountForm(draft)
    await title(wrapper).setValue('저녁 식사')
    expect(model.value.title).toBe('저녁 식사')
    expect(draft.title).toBe('')
  })

  it('결제자를 바꾸면 남는 원을 부담하는 사람도 바뀐다', async () => {
    const { wrapper } = mountForm({ ...empty, amountWon: 100000, shareMemberIds: [1, 2, 4] })
    chip(wrapper, '누가 냈나요?', '하람').element.click()
    await nextTick()
    expect(wrapper.text()).toContain('(남는 1원은 하람)')
  })

  describe('NT72 다른 멤버가 연 지출은 읽기 전용', () => {
    const saved: ExpenseDraft = {
      amountWon: 30000,
      title: '전기포트',
      payerMemberId: 1,
      shareMemberIds: [1, 2, 3, 4],
    }

    it('칸을 바꿀 수 없고 누르면 blocked를 알린다', async () => {
      const { wrapper } = mountForm(saved, true)
      expect(amount(wrapper).attributes('readonly')).toBeDefined()
      expect(title(wrapper).attributes('readonly')).toBeDefined()
      await amount(wrapper).trigger('click')
      expect(wrapper.emitted('blocked')).toHaveLength(1)
      expect(wrapper.text()).toContain('나눌 사람 · 4명, 1명당 7,500원')
    })

    it('결제자는 고른 사람 칩 하나만 보이고, 칩을 눌러도 blocked를 알린다', async () => {
      const { wrapper, model } = mountForm(saved, true)
      expect(() => chip(wrapper, '누가 냈나요?', '하람')).toThrow(
        "'누가 냈나요?'의 '하람' 칩이 없어요",
      )
      chip(wrapper, '누가 냈나요?', '시온').element.click()
      chip(wrapper, '나눌 사람', '하람').element.click()
      await nextTick()
      expect(wrapper.emitted('blocked')).toHaveLength(2)
      expect(model.value).toEqual(saved)
    })

    it('키보드로 글자를 치거나 지워도 blocked를 알리고, Tab과 복사는 알리지 않는다', async () => {
      const { wrapper } = mountForm(saved, true)
      await amount(wrapper).trigger('keydown', { key: '5' })
      await title(wrapper).trigger('keydown', { key: 'Backspace' })
      await title(wrapper).trigger('keydown', { key: 'Tab' })
      await title(wrapper).trigger('keydown', { key: 'c', metaKey: true })
      expect(wrapper.emitted('blocked')).toHaveLength(2)
    })
  })
})
