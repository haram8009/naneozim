import type { Meta, StoryObj } from '@storybook/vue3-vite'
import ItemConditionSheet from './ItemConditionSheet.vue'

const meta = {
  component: ItemConditionSheet,
  args: {
    condition: { kind: 'battery', types: ['보조배터리', '기기 내장'], removableFor: ['기기 내장'] },
  },
} satisfies Meta<typeof ItemConditionSheet>
export default meta
type Story = StoryObj<typeof meta>

export const Battery: Story = {}
export const WattHours: Story = {
  args: { initial: { kind: 'battery', type: '보조배터리', mode: 'wh', wh: 100 } },
}
export const RatedVoltage: Story = {
  args: {
    initial: {
      kind: 'battery',
      type: '기기 내장',
      removable: false,
      mode: 'mah',
      mah: 10000,
      voltage: 3.7,
      wh: 37,
    },
  },
}
export const Liquid: Story = {
  args: {
    condition: { kind: 'liquid', quantity: 2 },
    initial: { kind: 'liquid', ml: 150, quantity: 2 },
  },
}
export const LiquidException: Story = {
  args: { condition: { kind: 'liquid', quantity: 1, exceptions: ['해당 없음', '의약품'] } },
}
