import type { Meta, StoryObj } from '@storybook/vue3-vite'
import AppTextField from './AppTextField.vue'

const meta = {
  title: 'UI/AppTextField',
  component: AppTextField,
  args: { label: '여행방에서 쓸 내 이름', modelValue: '' },
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof AppTextField>

export default meta
type Story = StoryObj<typeof meta>

/** 입력칸에 붙는 속성(placeholder·inputmode·disabled)은 props가 아니라 템플릿으로 넘긴다. */
const withAttrs =
  (attrs: string): Story['render'] =>
  (args) => ({
    components: { AppTextField },
    setup: () => ({ args }),
    template: `<AppTextField v-bind="args" ${attrs} />`,
  })

/** Input {state=default} 빈 칸 + 글자 수(여행방 만들기 · 처음 진입) */
export const Empty: Story = { args: { maxLength: 10 }, render: withAttrs('placeholder="예: 시온"') }

/** 값 있음 + 글자 수(Forms/Text field) */
export const WithCounter: Story = { args: { modelValue: '시온', maxLength: 10 } }

/** Forms/Input with unit: 단위(내 짐 수정 1122:8205) */
export const WithSuffix: Story = {
  args: { label: '무게 (1개)', modelValue: '0.2', suffix: 'kg' },
  render: withAttrs('inputmode="decimal"'),
}

/** 아래 안내 글(내 짐 수정 1122:8205의 무게 칸) */
export const WithHint: Story = {
  args: {
    label: '무게 (1개)',
    modelValue: '0.2',
    suffix: 'kg',
    hint: '합계 0.2 kg',
  },
}

/** Input {state=error}. Figma에 오류 문구가 없어 문구는 예시다. */
export const Error: Story = {
  args: { label: '어디로 가나요?', modelValue: '', error: '목적지를 넣어 주세요.' },
}

/** Input {interaction=disabled} */
export const Disabled: Story = {
  args: { label: '어디로 가나요?', modelValue: '도쿄' },
  render: withAttrs('disabled'),
}
