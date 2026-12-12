import type { Meta, StoryObj } from '@storybook/vue3-vite'
import SwitchRow from './SwitchRow.vue'

const meta = {
  title: 'Components/SwitchRow',
  component: SwitchRow,
  decorators: [() => ({ template: '<div class="max-w-90 p-5"><story /></div>' })],
} satisfies Meta<typeof SwitchRow>

export default meta
type Story = StoryObj<typeof meta>

/** 동행자에게 공개 · 꺼짐(Figma 내 짐 추가 · 개인 1122:9111) */
export const Off: Story = {
  args: {
    modelValue: false,
    label: '동행자에게 공개',
    description: '무게만 비공개 짐 합계에 더해져요.',
  },
}

/** 동행자에게 공개 · 켜짐(Figma 내 짐 수정 · 개인 1122:8205) */
export const On: Story = {
  args: {
    modelValue: true,
    label: '동행자에게 공개',
    description: '이름과 무게가 동행자에게 보여요.',
  },
}
