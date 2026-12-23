import type { Meta, StoryObj } from '@storybook/vue3-vite'
import SwitchRow from './SwitchRow.vue'

const meta = {
  title: 'Molecules/SwitchRow',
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

/** 상자 없는 목록 줄(Figma AI 전송 설정 1471:53897) */
export const Plain: Story = {
  args: {
    modelValue: true,
    variant: 'plain',
    label: '물품명 자동 분석',
    description: '짐 이름을 AI에 보내 비슷한 품목을 찾아요.',
  },
}

/** 설명 없는 줄(Figma 이용 분석 철회 1471:58328) */
export const LabelOnly: Story = {
  args: { modelValue: true, variant: 'plain', label: '이용 기록 전송' },
}

/** 동행자에게 공개 · 켜짐(Figma 내 짐 수정 · 개인 1386:7143) */
export const On: Story = {
  args: {
    modelValue: true,
    label: '동행자에게 공개',
    description: '이름과 무게가 동행자에게 보여요.',
  },
}
