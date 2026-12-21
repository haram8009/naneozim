import type { Meta, StoryObj } from '@storybook/vue3-vite'
import MyBagCard from './MyBagCard.vue'

const meta = {
  title: 'Organisms/MyBagCard',
  component: MyBagCard,
  args: {
    tripId: 'tokyoTrip_42',
    baggage: { noFlight: false, cabinAllowanceG: 7000, checkedAllowanceG: 15000, bagWeightG: 0 },
    bag: { cabinTotalG: 600, checkedTotalG: 3500, cabinOverG: 0, checkedOverG: 0 },
  },
  decorators: [() => ({ template: '<div class="max-w-90 p-5"><story /></div>' })],
} satisfies Meta<typeof MyBagCard>

export default meta
type Story = StoryObj<typeof meta>

/** 허용량 안 (Figma 1127:4922) */
export const WithinAllowance: Story = {}

/** 위탁 허용량 초과 */
export const Overweight: Story = {
  args: { bag: { cabinTotalG: 600, checkedTotalG: 16200, cabinOverG: 0, checkedOverG: 1200 } },
}

/** 위탁 허용량 0kg: 위탁 줄을 그리지 않는다 */
export const ZeroCheckedAllowance: Story = {
  args: {
    baggage: { noFlight: false, cabinAllowanceG: 10000, checkedAllowanceG: 0, bagWeightG: 0 },
    bag: { cabinTotalG: 4100, checkedTotalG: 0, cabinOverG: 0, checkedOverG: 0 },
  },
}

/** 허용량 없음 (Figma 1122:8361) */
export const NoAllowance: Story = { args: { baggage: null } }

/** 항공편 없음 */
export const NoFlight: Story = {
  args: {
    baggage: { noFlight: true, cabinAllowanceG: null, checkedAllowanceG: null, bagWeightG: 0 },
  },
}
