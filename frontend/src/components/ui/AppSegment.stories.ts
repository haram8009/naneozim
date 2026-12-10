import type { Meta, StoryObj } from '@storybook/vue3-vite'
import AppSegment from './AppSegment.vue'

const routes = [
  { value: 'DOMESTIC', label: '국내' },
  { value: 'INTERNATIONAL', label: '국제' },
]
const locations = [
  { value: 'CABIN', label: '기내' },
  { value: 'CHECKED', label: '위탁' },
  { value: 'ON_BODY', label: '몸에 지님' },
]

const meta = {
  title: 'UI/AppSegment',
  component: AppSegment,
  args: { label: '국내와 국제 중 어디인가요?', options: routes, modelValue: null },
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof AppSegment<string>>

export default meta
type Story = StoryObj<typeof meta>

/** 아무것도 고르지 않음(여행방 만들기 · 처음 진입) */
export const Empty: Story = { args: { hint: '짐 목록과 반입 기준이 달라져요.' } }

/** {options=2} 고름 */
export const TwoOptions: Story = { args: { modelValue: 'INTERNATIONAL' } }

/** {options=3} 고름(내 짐 수정 1122:8205) */
export const ThreeOptions: Story = {
  args: { label: '어디에 넣나요?', options: locations, modelValue: 'CHECKED' },
}

/** Segment option {interaction=disabled}: 바꿀 수 없을 때(공용 짐 수정 · 지출 있음 · 다른 멤버 1122:7517) */
export const Disabled: Story = {
  args: { label: '어디에 넣나요?', options: locations, modelValue: 'CHECKED', disabled: true },
}
