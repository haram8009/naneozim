import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockMyItems } from '@/mocks/handlers'
import MyItemRow from './MyItemRow.vue'

const items = mockMyItems().items.map(({ item }) => item)

const meta = {
  title: 'Components/MyItemRow',
  component: MyItemRow,
  decorators: [() => ({ template: '<ul class="px-5"><story /></ul>' })],
} satisfies Meta<typeof MyItemRow>

export default meta
type Story = StoryObj<typeof meta>

/** 안 챙김 · 위탁 · 예상 무게 */
export const Unchecked: Story = { args: { item: items[6]! } }

/** 챙김 · 몸에 지님 */
export const Checked: Story = { args: { item: items[2]! } }

/** 무게를 아는 짐(예상 없음) · 기내 */
export const KnownWeight: Story = { args: { item: items[0]! } }

/** 무게를 모르는 짐 */
export const NoWeight: Story = { args: { item: { ...items[3]!, weightG: null } } }

/** 띄어쓰기 없는 긴 이름(최대 20자) */
export const LongName: Story = { args: { item: { ...items[5]!, name: 'PortableBatteryPackX' } } }
