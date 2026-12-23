import type { Meta, StoryObj } from '@storybook/vue3-vite'
import ItemConditionField from './ItemConditionField.vue'

const meta = {
  component: ItemConditionField,
  args: { fields: ['BATTERY_WH'], conditions: null, missing: true },
} satisfies Meta<typeof ItemConditionField>
export default meta
type Story = StoryObj<typeof meta>

/** 용량을 몰라 판정하지 못함 */
export const Missing: Story = {}
/** 넣은 용량 */
export const Filled: Story = {
  args: { conditions: { batteryMah: 20000, batteryVoltage: 3.7 }, missing: false },
}
/** 물을 것이 여러 가지이고 일부만 넣음 */
export const Several: Story = {
  args: { fields: ['AEROSOL', 'CONTAINER_ML', 'BLADE_LENGTH_CM'], conditions: { aerosol: true } },
}
