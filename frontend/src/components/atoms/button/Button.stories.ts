import type { Meta, StoryObj } from '@storybook/vue3-vite'
import Button from './Button.vue'

const meta = {
  title: 'Atoms/Button',
  component: Button,
  argTypes: {
    variant: { control: 'inline-radio', options: ['primary', 'secondary', 'ghost'] },
    size: { control: 'inline-radio', options: ['lg', 'md'] },
  },
  render: (args) => ({
    components: { Button },
    setup: () => ({ args }),
    template:
      '<div class="flex flex-col p-5"><Button v-bind="args">{{ args.default }}</Button></div>',
  }),
} satisfies Meta<typeof Button>

export default meta
type Story = StoryObj<typeof meta>

/** 주 버튼: 짐 추가의 '추가', 짐 수정의 '저장' */
export const Primary: Story = { args: { default: '추가' } }

/** 주 버튼 · 못 누름: 이름이 비었거나 보내는 중 */
export const PrimaryDisabled: Story = { args: { default: '추가', disabled: true } }

/** 확인 시트의 '취소' */
export const Secondary: Story = { args: { default: '취소', variant: 'secondary' } }

/** 확인 시트의 '취소' · 삭제를 보내는 중 */
export const SecondaryDisabled: Story = {
  args: { default: '취소', variant: 'secondary', disabled: true },
}

/** 공용 짐 삭제 확인 · 지출 있음의 '짐과 지출 지우기'(1122:7704) */
export const Danger: Story = { args: { default: '짐과 지출 지우기', variant: 'danger' } }

/** 짐 수정의 '짐 삭제' */
export const Ghost: Story = { args: { default: '짐 삭제', variant: 'ghost', size: 'md' } }

/** 짐 수정의 '짐 삭제' · 저장하는 중 */
export const GhostDisabled: Story = {
  args: { default: '짐 삭제', variant: 'ghost', size: 'md', disabled: true },
}
