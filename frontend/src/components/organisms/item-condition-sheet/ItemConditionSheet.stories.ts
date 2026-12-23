import type { Meta, StoryObj } from '@storybook/vue3-vite'
import ItemConditionSheet from './ItemConditionSheet.vue'

/** Figma 배터리 1453:8204 · 액체류 1453:8386 · 날붙이 1453:25795 · 복수 조건 1453:8755 */
const meta = {
  component: ItemConditionSheet,
  args: { fields: ['BATTERY_WH'], quantity: 1, initial: null },
} satisfies Meta<typeof ItemConditionSheet>
export default meta
type Story = StoryObj<typeof meta>

export const Battery: Story = { args: { initial: { batteryMah: 10000, batteryVoltage: 3.7 } } }
export const BatteryWh: Story = { args: { initial: { batteryWh: 100 } } }
export const Empty: Story = {}
export const Liquid: Story = {
  args: { fields: ['CONTAINER_ML'], quantity: 2, initial: { containerMl: 50 } },
}
export const LiquidWithoutQuantity: Story = {
  args: { fields: ['CONTAINER_ML'], quantity: undefined },
}
export const InvalidLength: Story = {
  args: { fields: ['BLADE_LENGTH_CM'], initial: { bladeLengthCm: 4.125 } },
}
export const Spray: Story = {
  args: { fields: ['AEROSOL', 'CONTAINER_ML'], initial: { aerosol: true, containerMl: 120 } },
}
export const SprayUnanswered: Story = { args: { fields: ['AEROSOL'] } }
export const Blade: Story = {
  args: { fields: ['BLADE_LENGTH_CM'], initial: { bladeLengthCm: 4 } },
}
export const Tool: Story = {
  args: {
    fields: ['TOOL_TYPE', 'TOOL_LENGTH_CM'],
    initial: { toolType: 'OTHER', toolLengthCm: 9.5 },
  },
}
export const Driver: Story = {
  args: { fields: ['TOOL_TYPE', 'BLADE_LENGTH_CM'], initial: { toolType: 'DRIVER' } },
}
export const Steps: Story = { args: { fields: ['BATTERY_WH', 'BLADE_LENGTH_CM'] } }
