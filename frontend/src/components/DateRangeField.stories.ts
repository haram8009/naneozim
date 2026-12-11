import type { Meta, StoryObj } from '@storybook/vue3-vite'
import DateRangeField from './DateRangeField.vue'

/** 카드를 누르면 달력이 펼쳐진다. 출발 → 종료를 차례로 눌러 본다. */
const meta = {
  title: 'Components/DateRangeField',
  component: DateRangeField,
  decorators: [() => ({ template: '<div class="w-90 p-5"><story /></div>' })],
  args: { today: '2026-12-01', startDate: null, endDate: null },
} satisfies Meta<typeof DateRangeField>

export default meta
type Story = StoryObj<typeof meta>

/** 처음 진입 (Figma 1122:5481) */
export const Empty: Story = {}

/** 기본 (Figma 1122:5542) */
export const Selected: Story = { args: { startDate: '2026-12-03', endDate: '2026-12-06' } }

/** 당일치기 (Figma 1122:5778) */
export const SameDay: Story = { args: { startDate: '2026-12-03', endDate: '2026-12-03' } }

/** 지난 출발일 오류 (Figma 1122:5800) */
export const PastStart: Story = {
  args: {
    today: '2026-12-01',
    startDate: '2026-11-28',
    endDate: '2026-12-03',
    error: '출발일은 오늘이나 이후여야 해요',
  },
}
