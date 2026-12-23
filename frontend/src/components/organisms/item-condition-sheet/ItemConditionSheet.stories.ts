import type { Meta, StoryObj } from '@storybook/vue3-vite'
import ItemConditionSheet from './ItemConditionSheet.vue'

/** Figma 배터리 1453:8204 */
const meta = {
  component: ItemConditionSheet,
  args: { initial: null },
} satisfies Meta<typeof ItemConditionSheet>
export default meta
type Story = StoryObj<typeof meta>

export const Battery: Story = { args: { initial: { batteryMah: 10000, batteryVoltage: 3.7 } } }
export const BatteryWh: Story = { args: { initial: { batteryWh: 100 } } }
export const Empty: Story = {}
