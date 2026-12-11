import type { Meta, StoryObj } from '@storybook/vue3-vite'
import ProgressBar from './ProgressBar.vue'

const meta = {
  title: 'Components/ProgressBar',
  component: ProgressBar,
  decorators: [() => ({ template: '<div class="max-w-90 p-5"><story /></div>' })],
} satisfies Meta<typeof ProgressBar>

export default meta
type Story = StoryObj<typeof meta>

/** 챙긴 짐 55% */
export const Brand: Story = { args: { value: 55, label: '챙긴 짐' } }

/** 허용량을 넘은 가방 줄 */
export const Danger: Story = { args: { value: 100, tone: 'danger' } }

/** 회색 칸 안에서도 빈 부분이 보인다 */
export const OnSurface: Story = {
  args: { value: 9 },
  decorators: [() => ({ template: '<div class="rounded-md bg-surface p-4"><story /></div>' })],
}

/** 홈 멤버 카드의 가방 남은 정도(Figma Display/Meter tone=bag) */
export const Ink: Story = { args: { value: 74, tone: 'ink' } }
